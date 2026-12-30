# Owly Kids — Mərhələ 1

Açıq (uşağın xəbəri olan) valideyn nəzarəti proqramının uşaq tərəfi.
Bu ilk mərhələ **ekran vaxtı** və **tətbiq istifadə hesabatını** göstərir.

## Nə edir
- Android-in rəsmi `UsageStatsManager` API-si ilə bu günün tətbiq istifadəsini oxuyur
- Hər tətbiqin nə qədər işlədiyini (ön planda) və ümumi ekran vaxtını göstərir
- Görünən Owly ikonu ilə — gizli deyil

## APK-nı GitHub ilə yığmaq (tövsiyə olunan yol)
Bu layihədə hazır bir GitHub Actions workflow var (`.github/workflows/build.yml`).
1. GitHub-da yeni boş repo yarat (məs. `owly-kids`)
2. Bu qovluğun bütün fayllarını repoya yüklə / push et (`main` budağına)
3. Push bitən kimi **Actions** tabında "Build APK" işi öz-özünə başlayır
4. İş bitəndə həmin işin səhifəsində **Artifacts** bölməsindən `owly-debug-apk`
   faylını endir — içində `app-debug.apk` var
5. APK-nı telefona at və qur

`workflow_dispatch` da var — istəsən Actions tabından əl ilə də işə sala bilərsən.

## Alternativ: Android Studio ilə yığmaq
1. Android Studio-nu aç
2. `File > Open` → bu qovluğu (`owly-kids`) seç
3. Gradle sinxronizasiyasını gözlə
4. `Run` ilə telefona qur, ya da `Build > Build APK(s)` ilə APK düzəlt

## İlk işə salanda
Tətbiq "Usage access" (İstifadəyə giriş) icazəsi istəyəcək — bu, Android-in
xüsusi icazəsidir, Ayarlardan verilir. "Ayarları aç" düyməsinə bas,
siyahıdan **Owly**-ni seç, icazəni aktiv et, sonra geri qayıt və "yoxla" bas.

## Texniki seçimlər
- Kotlin + Jetpack Compose (Material 3)
- `minSdk 24`, `targetSdk 34`
- Paket adı: `com.owly.kids`

## Növbəti mərhələlər (plan)
- Mərhələ 2: xəritədə canlı məkan (`FusedLocationProvider`)
- Mərhələ 3: tətbiq bloklama + cədvəl (`AccessibilityService` / `DevicePolicyManager`)
- Mərhələ 4: valideyn telefonu ilə əlaqə (server/Firebase) — uzaqdan baxış
- Mərhələ 5: göstəricili canlı ekran paylaşımı (`MediaProjection`)

## Qeyd
Bu layihə qoruyucu, açıq nəzarət üçündür. Gizli kamera/mikrofon izləməsi
və ya tətbiqi gizlədən/silinməyən edən hər hansı funksiya buraya daxil deyil.
