# PC Spekar

ফোন = পিসির স্পিকার + মাইক (ওয়াইফাইয়ের মাধ্যমে)।

- `server/` : পিসির প্রোগ্রাম (Python, Windows)
- `android/` : ফোনের অ্যাপ (Kotlin)
- `.github/workflows/build.yml` : GitHub Actions (exe ও apk অটো বিল্ড)

## স্পিকার
পিসি ও ফোন একই ওয়াইফাইতে রেখে পিসিতে `PC-Spekar.exe` চালান, ফোনের অ্যাপে আইপি দিয়ে **শুরু করুন** চাপুন।

## মাইক (ফোন -> পিসি)
1. পিসিতে VB-Cable ইনস্টল করুন: https://vb-audio.com/Cable/ (ইনস্টলের পর পিসি রিস্টার্ট)
2. অ্যাপে মাইকের টিক দিন।
3. পিসির অ্যাপে (Discord, Zoom, OBS ইত্যাদি) মাইক হিসেবে **CABLE Output (VB-Audio Virtual Cable)** বেছে নিন।

## Firewall
UDP পোর্ট 5005 ও 5006 খুলতে হবে (Admin PowerShell):
```
netsh advfirewall firewall add rule name="PC Audio" dir=in action=allow protocol=UDP localport=5005,5006
```
