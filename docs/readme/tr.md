<p align="center">
  <img src="../../docs/images/logo.svg" alt="CMP logosu" width="336">
</p>

<h1 align="center">Structured Barebone CMP</h1>

<p align="center">Kotlin Multiplatform ve Compose ile Android, iOS ve Windows uygulamaları için başlangıç noktası.</p>

<p align="center"><a href="#kolay-kurulum">Kolay kurulum</a> · <a href="#çalıştırma">Çalıştırma</a> · <a href="#neler-hazır-geliyor">Neler hazır geliyor</a> · <a href="#geliştirme">Geliştirme</a> · <a href="#belgeler">Belgeler</a></p>

<p align="center"><a href="../../README.md">English</a> · <b>Türkçe</b> · <a href="ru.md">Русский</a> · <a href="zh.md">中文</a></p>

Üç platform için tek kod; giriş, gezinme, temalar, diller ve testler hazır gelir. Küçük tutabilir ya da hesap işlemleri, resimler ve
birden çok kurum desteğini modül olarak ekleyebilirsiniz.

Burada web istemcisi yoktur. Ayrı React tabanı (`BaseReactFrontendProject`) bu şablonla kodu değil, API sözleşmesini paylaşır.

## Kolay kurulum

[git](https://git-scm.com/downloads) ve [JDK 17 ya da yenisi](https://adoptium.net/) gerekir; uygulamayı derlemek için ayrıca
[Android SDK](https://developer.android.com/studio).

```bash
git clone https://github.com/RidvanGNC/StructuredBareboneCmpProject.git
cd StructuredBareboneCmpProject
```

Sonra menüyü açın. İlk açılış bir iki dakika sürer.

<table align="center">
  <tr><th align="left">Sistem</th><th align="left">Menü nasıl açılır</th></tr>
  <tr><td>Windows</td><td><code>scripts\setup.cmd</code> dosyasına çift tıklayın ya da terminalde: <code>.\scripts\setup.cmd</code></td></tr>
  <tr><td>macOS, Linux</td><td><code>scripts/setup.sh</code></td></tr>
</table>

<kbd>↑</kbd> <kbd>↓</kbd> ile seçilir, <kbd>Space</kbd> işaretler, <kbd>Enter</kbd> ilerletir, <kbd>Esc</kbd> geri döner. Emin değilseniz <kbd>Enter</kbd>'a basın: önerilen
yanıt zaten seçilidir. Menü İngilizcedir.

<p align="center">
  <img src="../../docs/images/setup-menu.png" alt="Terminaldeki kurulum menüsü: yanıtlanan sorular ve isteğe bağlı modüllerin seçimi" width="720">
</p>

Menü, uygulamanızı kendi adı, kimliği ve git deposuyla yeni bir klasöre yazar. Bu klasörde hiçbir şey değişmez; yeni klasörde de
şablonun adı kalmaz.

<details>
<summary>Menüsüz kurulum: tek komut</summary>

```bash
scripts/setup.sh new ../field-notes --yes --name "Field Notes" --id com.example.field_notes --packages account
```

`--yes` hiçbir şey sormaz; yazmadığınız seçenek varsayılan değerini alır. Windows'ta `scripts\setup.cmd` yazın.

| Seçenek | Anlamı |
| --- | --- |
| `--platforms android,desktop,ios` | hangi uygulamalar; varsayılan hepsi |
| `--backend https://api.example.com` | backend adresi; varsayılan yok |
| `--accounts auto\|none\|optional\|required` | giriş; varsayılan olarak backend varsa zorunlu, yoksa kapalı |
| `--language system\|en\|tr` | ilk dil; varsayılan cihazın dili |
| `--packages account,images,tenant` | isteğe bağlı modüller; varsayılan hiçbiri |
| `--no-sample`, `--no-maintenance`, `--no-git` | örnek sayfaları, haftalık güncellemeyi ya da git deposunu dışarıda bırakır |
| `--dry-run` | ne olacağını gösterir, hiçbir şey yazmaz |
| `--plain` | menü yerine satır satır sorar (ekran okuyucu için de uygundur) |

Bütün seçenekler: [kurulum aracı](../../tools/setup/README.md).

</details>

## Çalıştırma

Komutlar hem bu klasörde hem oluşturduğunuz uygulamada çalışır. PowerShell'de `./gradlew` yerine `.\gradlew` yazın.

```bash
./gradlew :desktopApp:run              # masaüstü penceresi
./gradlew :androidApp:installDebug     # Android cihazı ya da emülatörü
./gradlew generateIosConfig            # iOS, Mac üzerinde; sonra iosApp/iosApp.xcodeproj açılır
```

Backend adresi verilmezse uygulama örnek veri gösterir. Bu hâliyle gerçek bir kullanıcıya giriş yaptırmaz ve yetki vermez.

| Platform | Paket | Durum |
| --- | --- | --- |
| Android | APK, AAB | derlendi ve test edildi |
| Windows | MSI | derlendi ve test edildi; kurulum paketinin kendisi henüz denenmedi |
| iOS | henüz yok | ortak kod derleniyor; **uygulama burada test edilmiyor**, aşağıya bakın |
| macOS, Linux | yok | yalnız geliştirme için; oturum token'ları orada **şifresiz** saklanır |

> [!IMPORTANT]
> **Bu repoda iOS testleri yapılmıyor.** iOS sürümüne güvenmeden önce uygulamayı kendi ortamınızda derleyip testlerini çalıştırın: Xcode
> kurulu bir Mac'te ya da kendi GitHub reponuzda. Orada [ci.yml](../../.github/workflows/ci.yml) içindeki `ios` işi ikisini de yapar.

## Neler hazır geliyor

- **Uygulama iskeleti.** Telefona ve geniş pencereye uyan gezinme, açık ve koyu tema, İngilizce ve Türkçe metinler.
- **Giriş.** E-posta ve parola, yenilenen oturum, Android, Windows ya da iOS'un şifrelediği token'lar.
- **Backend.** OpenAPI sözleşmesine göre yazılmış istemci; yeniden deneme, anlaşılır hatalar ve eski sürüm denetimi.
- **Test edilen kurallar.** Unutulan kayıtları, elle yazılmış renkleri ve metinleri inceleme değil test yakalar.
- **Sürüm çıkarma.** Bir iş akışı Android dosyalarını (anahtarınızı ekleyince imzalı) ve imzasız Windows kurulum paketini taslak sürüm olarak
  üretir. Kendi reponuz için bir şablondur, burada çalıştırılmadı.
- **Güncelleme.** Windows'ta `scripts\maintenance.cmd run`, yeni kütüphane sürümleriyle test edilmiş tek bir commit hazırlar ve push etmez.
  Onu siz başlatırsınız, örneğin haftada bir; Docker, act ve Claude Code gerekir.

İsteğe bağlı modüller, yalnız seçerseniz uygulamaya girer:

| Modül | Ne ekler |
| --- | --- |
| [`account`](../../packages/account/README.md) | kayıt, parola sıfırlama ve değiştirme, oturumlar, hesap silme |
| [`device`](../../packages/device/README.md) | eşlenen cihazın anahtarıyla giriş; `account` yerine geçer |
| [`images`](../../packages/images/README.md) | sunucudan resimler, önbellekle |
| [`tenant`](../../packages/tenant/README.md) | birden çok kurum, her birinin kendi özellikleri |
| [`sample`](../../packages/sample/README.md) | örnek sayfalar; baştan kurulu gelen tek modül |

## Geliştirme

```bash
./gradlew jvmTest test                                    # testler
./gradlew -q :tools:ci:run --args="local"                 # CI'ın ana işi bu bilgisayarda; Docker ve act gerekir
```

Commit'ten önce [ci.yml](../../.github/workflows/ci.yml) içindeki görevleri çalıştırın. Metinleri ve testleriyle yeni bir sayfa:
`scripts/setup.sh feature new <ad>`.

## Belgeler

| Konu | Belge |
| --- | --- |
| Kararlar ve gerekçeleri | [docs/architecture-decisions.md](../../docs/architecture-decisions.md) |
| Sayfalar, menü, yetkiler, bağlantılar | [navigation/README.md](../../navigation/README.md) |
| Backend istemcisi, oturumlar, güvenli saklama | [data/README.md](../../data/README.md) |
| Renkler, ölçüler, kendi markanız | [theme/README.md](../../theme/README.md) |
| Birden çok kurum | [docs/tenant-architecture.md](../../docs/tenant-architecture.md) |
| API sözleşmeleri | [contracts/README.md](../../contracts/README.md) |
| Sürüm dosyaları ve imzalama | [docs/release.md](../../docs/release.md) |
| Sürüm numaraları | [VERSIONING.md](../../VERSIONING.md) |
| Kurulum aracı ve modüller | [tools/setup/README.md](../../tools/setup/README.md) |
| Yerel CI ve haftalık güncelleme | [tools/ci/README.md](../../tools/ci/README.md) |
| Yapay zekâ için kurallar | [AGENTS.md](../../AGENTS.md) |

## Lisans

[MIT](../../LICENSE): kişisel ve ticari kullanım ücretsizdir; değiştirebilir ve yaptığınızı satabilirsiniz. Bu deponun kopyasında telif satırı kalır. Kurulum aracıyla yaptığınız ürüne eklemeniz gerekmez; onun lisansını siz seçersiniz.
