# Kredit Audio Kereta Asli (`app/src/main/assets/audio/`)

Seluruh file rekaman asli berikut bersumber dari **Wikimedia Commons** (Public Domain / CC BY-SA 3.0 / CC BY-SA 4.0) dengan format standar **44.1 kHz Ogg Vorbis / 16-bit PCM WAV**:

| File | Deskripsi | Sumber & Pembuat | Lisensi |
| --- | --- | --- | --- |
| `motor_jr205.ogg` | Rekaman asli **JR East 205 Series** (Nambu Branch Line) | Wikimedia Commons — `Hitachi-Train` (`File:Nambu_branch_Line_205.ogg`) | Public Domain |
| `emu_run.ogg` | Rekaman perjalanan KRL **JR East E231 Series** | Wikimedia Commons — `Sulho` (`File:E231.ogg`) | CC BY-SA 3.0 |
| `emu_depart.ogg` | Rekaman akselerasi/keberangkatan KRL **JR West 207-1500** | Wikimedia Commons — `321keiHIKARI` (`File:207-1500hassya.ogg`) | CC BY-SA 3.0 |
| `horn_jp.wav` | Rekaman klakson kereta komuter Jepang | Wikimedia Commons — `JIRCTRAINZ` (`File:JP-Train_horn.wav`) | CC BY-SA 4.0 |
| `station_chime.ogg` | *Chime* pembuka pengumuman kereta Jepang | Wikimedia Commons — `My SEIN` (`File:Kyakusha-chime.ogg`) | Public Domain |
| `door_open_chime.ogg` | *Chime* pintu buka KRL Jepang (Keio 7105) | Wikimedia Commons — `E3uematsu` (`File:Keio_7105chime_open.ogg`) | CC BY-SA 3.0 |
| `door_close_chime.ogg` | *Chime* pintu tutup KRL Jepang (Keio 7103) | Wikimedia Commons — `E3uematsu` (`File:Keio_7103chime_close.ogg`) | CC BY-SA 3.0 |
| `door_buzzer.ogg` | Buzzer pintu KRL seri 103 (saudara tua JR 205) | Wikimedia Commons — `E3uematsu` (`File:Jnr103doorbuzzer_southdooropen.ogg`) | CC BY-SA 3.0 |
| `door_e3.ogg` | Rekaman mekanisme buka/tutup pintu KRL Jepang (E3-2000) | Wikimedia Commons — `Hitachi-Train` (`File:E3-2000_door_open&close.ogg`) | CC BY-SA 3.0 |

## Menambahkan Rekaman Pengumuman Asli Sendiri (Opsional)
Taruh file rekaman `.ogg`, `.mp3`, atau `.wav` pribadi Anda di folder ini (`app/src/main/assets/audio/`) dengan pola nama kode stasiun (huruf kecil, misalnya `jakk`, `jkt`, `boo`, `mri`):
- `ann_approach_<kode>.ogg` — diputar ~300 m sebelum tiba di stasiun
- `ann_arrive_<kode>.ogg` — diputar saat kereta berhenti & pintu dibuka
- `ann_depart_<kode>.ogg` — diputar saat pintu akan ditutup sebelum berangkat

Jika file rekaman khusus stasiun tidak ada, aplikasi otomatis memutar **`station_chime.ogg`** diikuti pengumuman Bahasa Indonesia via **Android Text-to-Speech (`id-ID`)**.
