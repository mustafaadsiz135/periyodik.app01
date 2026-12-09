# Elektron Katman

Ortaokul fen bilimleri dersi için bir Android uygulaması. Öğrenciler **Na, Cl ve Ca** atomlarının elektronlarını
**küp şekerlerle** katmanlara yerleştirir, uygulama da yerleştirmenin doğru olup olmadığını ölçer.

## Nasıl çalışır?

1. Öğrenci koyu renk (siyah, lacivert, koyu yeşil) bir kartonun ortasına elementin sembolünü yazar:
   beyaz/gümüş kalemle doğrudan kartona ya da küçük bir beyaz kâğıda siyah kalemle.
2. Uygulama kamerayla sembolü okur (cihaz üzerinde ML Kit yazı tanıma, internet gerekmez; açık renkli yazı da okunur).
   Okuyamazsa öğrenci Na / Cl / Ca düğmesine basar ve ekrana dokunarak merkezi gösterir.
3. Ekranda, kartondaki sembolün üzerinde çekirdek ve **4 katman halkası** açılır.
   Katman sayısı ipucu vermesin diye her element için 4 halka gösterilir; Na ve Cl'de 4. halka boş kalmalıdır.
4. Öğrenci ekrana bakarak küp şekerleri karton üzerinde halkaların üzerine yerleştirir ve **TAMAM**'a basar.
5. Uygulama her halkadaki şekerleri sayar ve dönüt verir:
   - halkalar doğruysa yeşil, yanlışsa kırmızı olur, her halkanın yanında sayılan şeker sayısı yazar;
   - "1. katman: 2 şeker ✓", "2. katman: 7 şeker ✗ eksik" gibi satırlar ve **doğruluk yüzdesi** gösterilir;
   - kural ipuçları verilir (ör. "1. katman en fazla 2 elektron alır", "Dış katmana geçmeden önce içteki katman dolmalı");
   - elektron sayısı ve doğru dizilim yalnızca doğru yapıldığında gösterilir;
   - sonuç sesli olarak da söylenir; deneme ve doğru sayısı ekranın üstünde tutulur.

Doğru dizilimler: Na 2-8-1, Cl 2-8-7, Ca 2-8-8-2.

## Şeker sayma yöntemi

`CapCore.kt` (Android'e bağımlı değildir, bilgisayarda test edilebilir):

- Halkaların çevresi bloklara bölünür, her bloğun zemin rengi (ortanca renk) bulunur.
- Her pikselin zeminden ne kadar farklı olduğu hesaplanır; koyu karton üzerindeki beyaz şeker büyük fark verir.
  Eşik Otsu yöntemiyle otomatik seçilir. Şeker tozu gibi küçük parçalar temizlenir.
- Bitişik pikseller gruplanır. Tek bir şekerin alanı tekil grupların ortanca alanından bulunur;
  birbirine değen şekerler alan oranıyla sayılır ve piksellerinin düştüğü katmanlara paylaştırılır.
- Çekirdeğin içindekiler (sembol, beyaz etiket), kalem gibi ince ve uzun nesneler ve kartonun dışına taşan geniş bölgeler sayılmaz.
- Yöntem beyaz kâğıt üzerindeki renkli nesnelerle (ör. renkli kapak) de çalışır.

Bilgisayardaki testlerde 140 yapay küp şeker sahnesinin (farklı karton renkleri, etiketli/etiketsiz sembol,
düzensiz ışık, parlama, şeker tozu, birbirine değen şekerler, kenarda görünen masa) hepsinde sayım doğru çıktı.

## Kullanım ipuçları

- **Koyu renk, mat** karton kullanın (A4 yeter, A3 daha rahat). Beyaz kâğıtta beyaz şeker görülmez.
- Sembolü beyaz kâğıda yazıp yapıştırırsanız kâğıt sarı çekirdek halkasının içinde kalsın.
- Telefonu kartonun 25–35 cm yukarısında sabit tutun. Şekerler halkalara sığmıyorsa **Halka boyutu** kaydırıcısını kullanın.
- Ortam karanlıksa **Fener** düğmesini açın.

## Derleme

Her `main` push'unda GitHub Actions APK'yı derler ve **Releases → latest** sayfasına `ElektronKatman.apk` olarak koyar.
Yerelde Android Studio ile de açılabilir (AGP 8.5.2, Kotlin 1.9.24, Gradle 8.7, minSdk 26).
