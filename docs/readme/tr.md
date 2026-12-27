# Structured Barebone CMP Project

Bu şablon; Android, iOS ve masaüstü giriş noktaları olan tek bir Kotlin Multiplatform ve Compose
uygulamasıdır.

**Web:** Bu depoda web istemcisi yoktur. Ayrı React base deposundan (`BaseReactFrontendProject`)
başlayın; bu şablonla UI, navigasyon, DI veya data kodunu değil, yalnızca backend sözleşmelerini paylaşır.

> **iOS doğrulanmadı.** iOS kodu derleniyor, ama uygulama simülatörde ya da cihazda hiç kurulup
> çalıştırılmadı. Bunu `.github/workflows/ci.yml` içindeki `ios` işi bir Mac üzerinde yapar; bu iş bir kez
> geçene kadar iOS'u denenmemiş sayın, geçince bu uyarıyı kaldırın. İşi kapatmak için (macOS dakikaları daha
> pahalıdır) depo değişkeni `IOS_CI` değerini `false` yapın.

## Platformlar

| Platform | Paket | Oturum token'ları nerede durur |
| --- | --- | --- |
| Android | APK ve AAB | Şifreli dosya, anahtarı Android Keystore'da |
| Windows masaüstü | MSI (tek masaüstü paketi) | Windows'un şifrelediği dosya (DPAPI) |
| macOS ve Linux masaüstü | Yok; geliştirme için Gradle ile, denenmedi | Yalnız sahibinin okuyabildiği **şifresiz** dosya |
| iOS | Yayın iş akışında yok; doğrulanmadı | Keychain |

macOS ya da Linux kullanıcılarına çıkacak bir ürün önce kendi kurulum paketini ve şifreli token saklamasını
eklemelidir; [data rehberi](../../data/README.md) ve [masaüstü rehberi](../../desktopApp/README.md).

## Yeni ürün

```bash
scripts\setup.cmd new          # Windows: soruları sorar, yeni bir klasöre yazar
scripts/setup.sh new           # Linux, macOS
scripts/setup.sh new ../field-notes --yes --name "Field Notes" --id com.example.field_notes --packages account
```

git ve JDK 17+ gerekir. Aynı araç modül kurar, kaldırır ve yeni modül oluşturur; [rehberi](../../tools/setup/README.md).

## Hızlı başlangıç

```bash
# Android
gradlew.bat :androidApp:assembleDebug

# Desktop / Windows
gradlew.bat :desktopApp:run
```

Gradle için JDK 17+ gerekir.

## Demo

Uygulama; paketler, çalışma alanı metrikleri ve aktivite içeren bir **Operations Workspace**
fixture’ı gösterir. Bu içerik canlı tenant entegrasyonu değildir. Bütün örnekler tek modüldedir:
[`packages/sample`](../../packages/sample/README.md). Nasıl çıkarılacağı o rehberdedir;
uygulama ve testler onsuz da çalışır. Backend bağlanmadan önce aşağıdaki
karar rehberleri okunmalıdır. Demo ekranlarında İngilizce ve Türkçe arasında geçiş yapılabilir;
seçim cihazda saklanır (mimari kararlardaki yerelleştirme bölümüne bakın).

## Kritik kararlar

| Karar | Varsayılan | Değiştirmeden önce |
| --- | --- | --- |
| Tenant modu | Single-tenant temel; multi-tenant opt-in | [tenant mimarisi](../tenant-architecture.md) |
| Web istemcisi | Ayrı React base (`BaseReactFrontendProject`) | [contracts rehberi](../../contracts/README.md) |
| Özellik dağıtımı | Sunucu entitlement’ının açtığı, yerelde derlenmiş paketler | [tenant paket rehberi](../../packages/tenant/README.md) |
| Kayıt, parola ve oturumlar | İsteğe bağlı paket, kurulu değil | [account paket rehberi](../../packages/account/README.md) |
| Hesap yerine cihaz anahtarıyla giriş | İsteğe bağlı paket, kurulu değil; account paketiyle birlikte kullanılmaz | [device paket rehberi](../../packages/device/README.md) |
| Uygulamayı açan bağlantılar | Derlemede host ya da şema verilene kadar kapalı | [gezinme rehberi](../../navigation/README.md) |
| Sunucudan resim | İsteğe bağlı `:packages:images`, kurulu gelmez | [resim paketi](../../packages/images/README.md) |
| Ortak sınır | Ortak istemci kodu değil, OpenAPI sözleşmesi | [contracts rehberi](../../contracts/README.md) |

## Sürümleme ve doğrulama

[VERSIONING.md](../../VERSIONING.md) dosyasına bakın. Commit öncesinde `.github/workflows/ci.yml` içindeki
görevleri çalıştırın.
