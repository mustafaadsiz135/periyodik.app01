# Elektron Katman

Ortaokul fen bilimleri dersi için bir Android uygulaması. Öğrenciler **Na, Cl ve Ca** atomlarının elektronlarını
**pet şişe kapaklarıyla** katmanlara yerleştirir, uygulama da yerleştirmenin doğru olup olmadığını ölçer.

## Nasıl çalışır?

1. Öğrenci beyaz bir kâğıda elementin sembolünü (Na, Cl veya Ca) yazar.
2. Uygulama kamerayla sembolü okur (cihaz üzerinde ML Kit yazı tanıma, internet gerekmez).
   Okuyamazsa öğrenci Na / Cl / Ca düğmesine basar ve ekrana dokunarak merkezi gösterir.
3. Ekranda, kâğıttaki sembolün üzerinde çekirdek ve **4 katman halkası** açılır.
   Katman sayısı ipucu vermesin diye her element için 4 halka gösterilir; Na ve Cl'de 4. halka boş kalmalıdır.
4. Öğrenci ekrana bakarak renkli kapakları kâğıt üzerinde halkaların üzerine yerleştirir ve **TAMAM**'a basar.
5. Uygulama her halkadaki kapakları sayar ve dönüt verir:
   - halkalar doğruysa yeşil, yanlışsa kırmızı olur, her halkanın yanında sayılan kapak sayısı yazar;
   - "1. katman: 2 kapak ✓", "2. katman: 7 kapak ✗ eksik" gibi satırlar ve **doğruluk yüzdesi** gösterilir;
   - kural ipuçları verilir (ör. "1. katman en fazla 2 elektron alır", "Dış katmana geçmeden önce içteki katman dolmalı");
   - sonuç sesli olarak da söylenir; deneme ve doğru sayısı ekranın üstünde tutulur.

Doğru dizilimler: Na 2-8-1, Cl 2-8-7, Ca 2-8-8-2.

## Kapak sayma yöntemi

`CapCore.kt` (Android'e bağımlı değildir, bilgisayarda test edilebilir):

- Halkaların çevresindeki her pikselin **renkliliği** (kroma = en büyük renk kanalı − en küçük renk kanalı) hesaplanır.
  Beyaz kâğıt, gölge ve siyah kalem düşük; renkli kapaklar yüksek değer verir.
- Eşik, Otsu yöntemiyle otomatik seçilir. Küçük gürültüler temizlenir, kapak üzerindeki parlamalar doldurulur.
- Bitişik pikseller gruplanır. Tek bir kapağın alanı yuvarlak tekil grupların ortanca alanından bulunur;
  birbirine değen kapaklar alan oranıyla sayılır ve piksellerinin düştüğü katmanlara paylaştırılır.
- Kalem gibi ince ve uzun nesneler, renkli masa gibi kenara taşan geniş bölgeler sayılmaz.

## Kullanım ipuçları

- Kırmızı, mavi, yeşil, sarı, turuncu gibi **canlı renkli** kapaklar kullanın; beyaz, şeffaf ve siyah kapaklar görülmez.
- Sembolü **koyu renk** kalemle yazın. Halkaların altında renkli masa olmasın (A3 ya da iki A4 kâğıt).
- Telefonu kâğıdın 30–40 cm yukarısında sabit tutun. Kapaklar halkalara sığmıyorsa **Halka boyutu** kaydırıcısını kullanın.
- Ortam karanlıksa **Fener** düğmesini açın.

## Derleme

Her `main` push'unda GitHub Actions APK'yı derler ve **Releases → latest** sayfasına `ElektronKatman.apk` olarak koyar.
Yerelde Android Studio ile de açılabilir (AGP 8.5.2, Kotlin 1.9.24, Gradle 8.7, minSdk 26).
