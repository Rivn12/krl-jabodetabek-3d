# Panduan Model 3D `.glb` (KRL Jabodetabek 3D)

Game ini sudah dilengkapi **loader glTF 2.0 Binary (`.glb`) native** (`GlbModelLoader.kt` + PBR shader `gltfProgram`).
Cukup taruh file `.glb` Anda di folder ini (`app/src/main/assets/models/`), lalu build ulang APK — game otomatis memuat model 3D asli tersebut tanpa perlu ubah kode!

## Nama File yang Didukung
Untuk setiap seri kereta (`jr205`, `tm6000`, `kfw` / `i9000` sesuai `TrainSpec.id`):
- **Gerbong depan (kabin):** `<trainId>_lead.glb` (contoh: `jr205_lead.glb`)
- **Gerbong tengah:** `<trainId>_mid.glb` (contoh: `jr205_mid.glb`)
- **Gerbong belakang (kabin):** `<trainId>_tail.glb` (contoh: `jr205_tail.glb`)
- **Alternatif 1 file untuk semua gerbong:** `<trainId>.glb` (contoh: `jr205.glb`)

Jika file `.glb` belum ada di folder ini, game otomatis memakai model procedural bawaan tanpa error/crash.

## Pengaturan Export di Blender (glTF 2.0 `.glb`)
1. **Format:** `glTF Binary (.glb)`
2. **Orientasi:**
   - **Sumbu atas:** `+Y Up` (centang *+Y Up* saat export glTF di Blender)
   - **Arah depan kereta:** `-Z` (hadap depan kepala kereta ke `-Z`)
   - **Panjang 1 gerbong ideal:** `~20.0 meter` (lebar `~2.88 m`, tinggi rel ke atap `~4.1 m`)
3. **Otomatis Grounding:** Loader otomatis menempelkan bagian terbawah roda ke permukaan rel (`y = 0`) dan menengahkan sumbu `X` & `Z`.
4. **Tekstur & Material PBR:**
   - Gunakan shader **Principled BSDF** dengan *Base Color* (PNG/JPEG tertanam di `.glb`), *Metallic*, *Roughness*, dan *Emission* (opsional untuk lampu/LED tujuan).
   - Kaca transparan: set *Alpha* < 1 dan *Blend Mode* = **Alpha Blend** (`BLEND`) atau **Alpha Clip** (`MASK`).
   - Pastikan **Apply Scale** (`Ctrl+A` → *Scale*) dan centang **Include → Normals / UVs** saat export.
