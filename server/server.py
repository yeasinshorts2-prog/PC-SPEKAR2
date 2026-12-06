"""
PC Spekar - PC Audio Server (Windows)
- স্পিকার: পিসির সাউন্ড (WASAPI loopback) ক্যাপচার করে UDP দিয়ে ফোনে পাঠায়।
- মাইক  : ফোনের মাইকের সাউন্ড UDP দিয়ে নিয়ে VB-Cable ("CABLE Input") এ বাজায়,
          তখন Windows-এ "CABLE Output" একটি মাইক্রোফোন হিসেবে দেখা যায়।
"""
import os
import socket
import sys
import threading
import tkinter as tk

import numpy as np
import pyaudiowpatch as pyaudio

PORT = 5005              # কন্ট্রোল + পিসি -> ফোন সাউন্ড
MIC_PORT = 5006          # ফোন -> পিসি মাইক সাউন্ড
CHUNK_MS = 10
MAX_PACKET_BYTES = 1400


# --------------------------------------------------------------------------
#  অডিও ইঞ্জিন (আগের লজিক একই, শুধু print এর বদলে state আপডেট করে)
# --------------------------------------------------------------------------
class Shared:
    """ইঞ্জিন ও UI এর মধ্যে ডেটা আদান-প্রদান"""
    def __init__(self):
        self.ip = "..."
        self.speaker = "খোঁজা হচ্ছে..."
        self.mic = "খোঁজা হচ্ছে..."
        self.mic_ok = False
        self.client = None      # ফোনের আইপি (কানেক্টেড থাকলে)
        self.error = None
        self.stop = False


def local_ip():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("8.8.8.8", 80))
        return s.getsockname()[0]
    except OSError:
        try:
            return socket.gethostbyname(socket.gethostname())
        except OSError:
            return "?"
    finally:
        s.close()


def find_loopback(p):
    wasapi = p.get_host_api_info_by_type(pyaudio.paWASAPI)
    spk = p.get_device_info_by_index(wasapi["defaultOutputDevice"])
    if spk.get("isLoopbackDevice"):
        return spk
    for lb in p.get_loopback_device_info_generator():
        if spk["name"] in lb["name"]:
            return lb
    raise RuntimeError("Loopback ডিভাইস পাওয়া যায়নি")


def find_cable_output(p):
    """VB-Cable এর প্লেব্যাক ডিভাইস ("CABLE Input") খোঁজা"""
    wasapi = p.get_host_api_info_by_type(pyaudio.paWASAPI)
    for i in range(p.get_device_count()):
        d = p.get_device_info_by_index(i)
        if (d["hostApi"] == wasapi["index"]
                and d["maxOutputChannels"] > 0
                and "CABLE Input" in d["name"]):
            return d
    return None


def engine(sh):
    p = pyaudio.PyAudio()
    sh.ip = local_ip()

    # ---------- স্পিকার (পিসি -> ফোন) ----------
    dev = find_loopback(p)
    rate = int(dev["defaultSampleRate"])
    src_ch = int(dev["maxInputChannels"])
    out_ch = 1 if src_ch == 1 else 2
    frames = min(rate * CHUNK_MS // 1000, MAX_PACKET_BYTES // (out_ch * 2))
    sh.speaker = f"{dev['name']}  ({rate} Hz)"

    # ---------- মাইক (ফোন -> পিসি) ----------
    cable = find_cable_output(p)
    mic_stream = None
    mic_rate = 0
    mic_ch = 0
    if cable:
        mic_rate = int(cable["defaultSampleRate"])
        mic_ch = int(cable["maxOutputChannels"])
        mic_stream = p.open(
            format=pyaudio.paInt16,
            channels=mic_ch,
            rate=mic_rate,
            output=True,
            output_device_index=cable["index"],
        )
        sh.mic = f"{cable['name']}  ({mic_rate} Hz)"
        sh.mic_ok = True
    else:
        sh.mic = "VB-Cable পাওয়া যায়নি (শুধু স্পিকার চলবে)"
        sh.mic_ok = False

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    mic_sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    if hasattr(socket, "SIO_UDP_CONNRESET"):
        sock.ioctl(socket.SIO_UDP_CONNRESET, False)
        mic_sock.ioctl(socket.SIO_UDP_CONNRESET, False)
    sock.bind(("0.0.0.0", PORT))
    mic_sock.bind(("0.0.0.0", MIC_PORT))

    state = {"client": None}

    def control():
        while True:
            try:
                data, addr = sock.recvfrom(64)
            except OSError:
                state["client"] = None
                sh.client = None
                continue
            msg = data.decode(errors="ignore")
            if msg == "hi":
                state["client"] = addr
                sh.client = addr[0]
                sock.sendto(f"{rate},{out_ch},{mic_rate}".encode(), addr)
            elif msg == "bye" and addr == state["client"]:
                state["client"] = None
                sh.client = None

    def mic_loop():
        while True:
            try:
                data, addr = mic_sock.recvfrom(4096)
            except OSError:
                continue
            c = state["client"]
            if not c or addr[0] != c[0] or mic_stream is None:
                continue
            data = data[: len(data) // 2 * 2]
            if not data:
                continue
            arr = np.frombuffer(data, dtype=np.int16)
            try:
                mic_stream.write(np.repeat(arr, mic_ch).tobytes())
            except OSError:
                pass

    threading.Thread(target=control, daemon=True).start()
    threading.Thread(target=mic_loop, daemon=True).start()

    stream = p.open(
        format=pyaudio.paInt16,
        channels=src_ch,
        rate=rate,
        input=True,
        input_device_index=dev["index"],
        frames_per_buffer=frames,
    )

    while not sh.stop:
        data = stream.read(frames, exception_on_overflow=False)
        if src_ch > 2:
            arr = np.frombuffer(data, dtype=np.int16).reshape(-1, src_ch)[:, :2]
            data = arr.tobytes()
        client = state["client"]
        if client:
            try:
                sock.sendto(data, client)
            except OSError:
                state["client"] = None
                sh.client = None


def engine_safe(sh):
    try:
        engine(sh)
    except Exception as e:  # UI তে এরর দেখানো হবে
        sh.error = str(e)


# --------------------------------------------------------------------------
#  সিম্পল উইন্ডো (UI)
# --------------------------------------------------------------------------
BG = "#14112b"
CARD = "#1f1a40"
TEXT = "#f2efff"
MUTED = "#9a93c9"
ACCENT = "#7c5cff"
GREEN = "#3ddc97"
AMBER = "#ffb84d"
RED = "#ff6b6b"
FONT = "Nirmala UI"   # Windows 10 এ বাংলা সাপোর্ট করে


def resource_path(name):
    base = getattr(sys, "_MEIPASS", os.path.dirname(os.path.abspath(__file__)))
    return os.path.join(base, name)


class App:
    def __init__(self, root, sh):
        self.root = root
        self.sh = sh
        root.title("PC Spekar")
        root.configure(bg=BG)
        root.geometry("420x480")
        root.resizable(False, False)
        try:
            root.iconbitmap(resource_path("icon.ico"))
        except Exception:
            pass

        # লোগো
        try:
            self.logo = tk.PhotoImage(file=resource_path("icon.png")).subsample(8, 8)  # 512 -> 64
            tk.Label(root, image=self.logo, bg=BG).pack(pady=(22, 4))
        except Exception:
            pass

        tk.Label(root, text="PC Spekar", font=(FONT, 20, "bold"), fg=TEXT, bg=BG).pack()
        tk.Label(root, text="ফোন = পিসির স্পিকার + মাইক", font=(FONT, 10), fg=MUTED, bg=BG).pack(pady=(0, 14))

        # আইপি কার্ড
        ip_card = tk.Frame(root, bg=CARD)
        ip_card.pack(fill="x", padx=24)
        tk.Label(ip_card, text="ফোনের অ্যাপে এই আইপি দিন", font=(FONT, 10), fg=MUTED, bg=CARD).pack(pady=(14, 0))
        self.ip_lbl = tk.Label(ip_card, text="...", font=("Consolas", 26, "bold"), fg=TEXT, bg=CARD)
        self.ip_lbl.pack(pady=(2, 6))
        self.copy_btn = tk.Button(
            ip_card, text="কপি করুন", font=(FONT, 10, "bold"), fg="white", bg=ACCENT,
            activebackground="#6a4be6", activeforeground="white", relief="flat",
            padx=16, pady=4, cursor="hand2", command=self.copy_ip)
        self.copy_btn.pack(pady=(0, 14))

        # স্ট্যাটাস
        st = tk.Frame(root, bg=BG)
        st.pack(fill="x", padx=24, pady=(16, 6))
        self.dot = tk.Canvas(st, width=16, height=16, bg=BG, highlightthickness=0)
        self.dot.pack(side="left")
        self.dot_item = self.dot.create_oval(2, 2, 14, 14, fill=AMBER, outline="")
        self.status_lbl = tk.Label(st, text="অপেক্ষা করছি...", font=(FONT, 12, "bold"), fg=TEXT, bg=BG)
        self.status_lbl.pack(side="left", padx=8)

        # ডিভাইস তথ্য
        info = tk.Frame(root, bg=BG)
        info.pack(fill="x", padx=24, pady=(4, 0))
        self.spk_lbl = self.info_row(info, "স্পিকার")
        self.mic_lbl = self.info_row(info, "মাইক")

        tk.Label(root, text="বন্ধ করতে উইন্ডোটি ক্লোজ করুন", font=(FONT, 9), fg=MUTED, bg=BG).pack(side="bottom", pady=12)

        root.protocol("WM_DELETE_WINDOW", self.close)
        self.tick()

    def info_row(self, parent, title):
        tk.Label(parent, text=title, font=(FONT, 9), fg=MUTED, bg=BG, anchor="w").pack(fill="x", pady=(8, 0))
        lbl = tk.Label(parent, text="...", font=(FONT, 10), fg=TEXT, bg=BG, anchor="w",
                       justify="left", wraplength=370)
        lbl.pack(fill="x")
        return lbl

    def copy_ip(self):
        self.root.clipboard_clear()
        self.root.clipboard_append(self.sh.ip)
        self.copy_btn.config(text="কপি হয়েছে ✓")
        self.root.after(1500, lambda: self.copy_btn.config(text="কপি করুন"))

    def tick(self):
        sh = self.sh
        self.ip_lbl.config(text=sh.ip)
        self.spk_lbl.config(text=sh.speaker)
        self.mic_lbl.config(text=sh.mic, fg=TEXT if sh.mic_ok else AMBER)
        if sh.error:
            self.dot.itemconfig(self.dot_item, fill=RED)
            self.status_lbl.config(text="এরর", fg=RED)
            self.spk_lbl.config(text=sh.error, fg=RED)
        elif sh.client:
            self.dot.itemconfig(self.dot_item, fill=GREEN)
            self.status_lbl.config(text=f"ফোন কানেক্টেড ({sh.client})", fg=GREEN)
        else:
            self.dot.itemconfig(self.dot_item, fill=AMBER)
            self.status_lbl.config(text="ফোনের জন্য অপেক্ষা করছি...", fg=TEXT)
        self.root.after(400, self.tick)

    def close(self):
        self.sh.stop = True
        self.root.destroy()
        os._exit(0)   # ব্যাকগ্রাউন্ড থ্রেড সহ পুরো প্রোগ্রাম বন্ধ


def main():
    sh = Shared()
    threading.Thread(target=engine_safe, args=(sh,), daemon=True).start()
    root = tk.Tk()
    App(root, sh)
    root.mainloop()


if __name__ == "__main__":
    main()
