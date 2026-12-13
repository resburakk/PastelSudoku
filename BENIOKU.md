# Pastel Sudoku

Pastel Blok ile aynı 7 temayı kullanan, sade görünümlü Sudoku oyunu.
Android 13 (API 33) ve üzeri, yalnızca dikey ekran.

## APK

GitHub her `main` güncellemesinde APK'yı kendisi derler. En son APK deponun **Releases** sayfasındadır.

## Oynanış

- 4 zorluk: **Kolay**, **Orta**, **Zor**, **Uzman**. Her bulmacanın tek bir çözümü vardır.
- Bir hücreye dokun, alttaki rakam tuşlarından birine bas. Tuşların altındaki küçük sayı o rakamdan kaç tane kaldığını gösterir.
- **Not** modunda rakamlar küçük not olarak yazılır. Doğru rakam yerleşince aynı satır, sütun ve kutudaki o rakamın notları kendiliğinden silinir.
- **Geri Al**, **Sil** ve **İpucu** (oyun başına 3) düğmeleri var.
- Yanlış rakam kırmızı görünür ve 1 hata sayılır. 3 hatada oyun biter. Bir kez **İkinci Şans** kullanılabilir.
- Satır, sütun ya da kutu tamamlanınca renkli bir dalga geçer.
- Üstteki duraklat düğmesi tahtayı gizler ve süreyi durdurur.

## Yıldızlar ve temalar

- Çözülen bulmaca: Kolay +1, Orta +2, Zor +3, Uzman +5 yıldız. Hatasız ve ipuçsuz çözüm +1 bonus.
- Pastel ve Gece temaları ücretsiz. Okyanus 3, Gün Batımı 6, Orman 10, Şeker 15, Neon 20 yıldızla açılır.
- Her zorluk için çözülen bulmaca sayısı ve en iyi süre "Yeni Oyun" ekranında görünür.

## Dosyalar

- `Sudoku.kt` – bulmaca üretici ve çözücü
- `SudokuGame.kt` – oyun kuralları, geri alma, kayıt
- `Profile.kt` – yıldızlar, temalar, istatistikler
- `Palette.kt` – temalar ve renkler
- `Sounds.kt` – ses efektleri (`res/raw`)
- `SudokuView.kt` – çizim, dokunma, animasyonlar, paneller
- `MainActivity.kt` – uygulama girişi
