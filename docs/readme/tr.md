# Structured Barebone CMP Project

Bu şablon; Android, iOS ve masaüstü giriş noktaları olan tek bir Kotlin Multiplatform ve Compose
uygulamasıdır.

**Web:** Bu depoda web istemcisi yoktur. Ayrı React base deposundan (`BaseReactFrontendProject`)
başlayın; bu şablonla UI, navigasyon, DI veya data kodunu değil, yalnızca backend sözleşmelerini paylaşır.

> **iOS doğrulanmadı.** iOS kodu derleniyor, ama uygulama simülatörde ya da cihazda hiç kurulup
> çalıştırılmadı. Bunu `.github/workflows/ci.yml` içindeki `ios` işi bir Mac üzerinde yapar; bu iş bir kez
> geçene kadar iOS'u denenmemiş sayın, geçince bu uyarıyı kaldırın. İşi kapatmak için (macOS dakikaları daha
> pahalıdır) depo değişkeni `IOS_CI` değerini `false` yapın.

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
fixture’ı gösterir. Bu içerik canlı tenant entegrasyonu değildir; backend bağlanmadan önce aşağıdaki
karar rehberleri okunmalıdır. Demo ekranlarında İngilizce ve Türkçe arasında geçiş yapılabilir;
seçim cihazda saklanır (mimari kararlardaki yerelleştirme bölümüne bakın).

## Kritik kararlar

| Karar | Varsayılan | Değiştirmeden önce |
| --- | --- | --- |
| Tenant modu | Single-tenant temel; multi-tenant opt-in | [tenant mimarisi](../tenant-architecture.md) |
| Web istemcisi | Ayrı React base (`BaseReactFrontendProject`) | [contracts rehberi](../../contracts/README.md) |
| Özellik dağıtımı | Sunucu entitlement’ının açtığı, yerelde derlenmiş paketler | [tenant paket rehberi](../../packages/tenant/README.md) |
| Ortak sınır | Ortak istemci kodu değil, OpenAPI sözleşmesi | [contracts rehberi](../../contracts/README.md) |

## Sürümleme ve doğrulama

[VERSIONING.md](../../VERSIONING.md) dosyasına bakın. Commit öncesinde `.github/workflows/ci.yml` içindeki
görevleri çalıştırın.
