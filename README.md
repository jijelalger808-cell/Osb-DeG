# OSB Scanner

ماسح محلي يكشف **الاعتماد المحتمل** للتطبيقات المثبتة على خدمات Google (GMS / Firebase / Play)، مخصص للهواتف التي أُزيلت منها خدمات Google Play.

A local scanner that reports the **possible dependency** of installed apps on Google services (GMS / Firebase / Play), built for phones where Google Play services were removed.

> **الحالة / Status:** نسخة ألفا (`0.1.0-alpha`). بُنيت عبر GitHub Actions وجُرّبت على جهاز واحد (crDroid بلا GMS)؛ لم تُختبر على أجهزة أخرى.
> Alpha. Built by GitHub Actions and run on one phone (crDroid, no GMS); not tested elsewhere.
>
> - وحدة `core` (قراءة DEX، الكتالوج، التقرير) مغطاة باختبارات JVM تعمل دون أندرويد.
>   The `core` module (DEX reading, catalog, report) is covered by JVM tests that run without Android.
> - وحدة `app` (الواجهة وقاعدة البيانات) تُبنى عبر workflow في `.github/workflows/build.yml` ولا اختبارات آلية لها بعد.
>   The `app` module (UI, database) is built by `.github/workflows/build.yml`; it has no automated tests yet.

اقرأ [NON-GOALS.md](NON-GOALS.md) أولًا: فيه ما لا يفعله المشروع وما لا يعد به.
Read [NON-GOALS.md](NON-GOALS.md) first: it lists what this project will not do and does not promise.

---

## ماذا يفعل / What it does

1. يقرأ قائمة التطبيقات المثبتة (تطبيقات المستخدم افتراضيًا، وتطبيقات النظام اختياريًا).
2. يفتح ملفات `classes*.dex` داخل كل APK (والـ splits) ويقرأ **جدول الأنواع** فقط (`type_ids`) و`class_defs`، دون تحميل الأصناف ولا تنفيذ أي كود.
3. يطابق أسماء الأنواع مع [كتالوج](core/src/main/kotlin/org/osb/scanner/core/GmsCatalog.kt) من بادئات مكتبات Google (الإشعارات، الخرائط، الموقع، Play Integrity، تسجيل الدخول، الفوترة، أثر ترخيص Play...).
4. يعرض لكل تطبيق الفئات المكتشفة، ولكل فئة: **أصناف معرّفة** داخل التطبيق، و**أنواع مُشار إليها فقط** (مذكورة ولا تُعرَّف داخله).
5. يعرض ملخصًا عبر كل تطبيقاتك: كم تطبيقًا يحتمل أن يعتمد على كل فئة.

يعمل كله على جهازك. لا يطلب صلاحية إنترنت أصلًا، ولا يقرأ بيانات التطبيقات ولا سجلاتها.
Everything runs on your device. The app does not even request the internet permission, and it does not read app data or logs.

## ما لا تعنيه النتائج / What results do NOT mean

- **اعتماد محتمل، ليس تشخيصًا.** وجود صنف من مكتبة Google لا يعني أن التطبيق سيتعطل بدونها؛ كثير من التطبيقات تضمّن المكتبات وتعمل بدونها. الربط بين مكتبة وتعطل فعلي يحتاج مرحلة لاحقة (CrashTracer).
  *Static trace, not a diagnosis.* Having a Google library class inside an app does not mean the app breaks without it. Linking a library to an actual failure is for a later phase (CrashTracer).
- **«أصناف معرّفة» ليست عدد استدعاءات.** هي عدد الأصناف المضمّنة فقط.
  *"Defined classes" is not a call count.* It only counts classes shipped inside the app.
- **قد تفوت بعض المكتبات (نتائج سالبة كاذبة).** التطبيقات التي تُخفي أسماء الأصناف (R8/ProGuard) أو تغلّف ملفات DEX أو تحمّلها وقت التشغيل قد لا تظهر مكتباتها.
  *Some libraries can be missed (false negatives).* Apps that obfuscate class names, pack their DEX files, or load code at runtime may not show their libraries.
- **الكتالوج كُتب يدويًا** ويحتاج مراجعة ومطابقة مع تطبيقات حقيقية. أرقام الإصدار `catalogVersion` تُحفظ مع كل نتيجة.
  *The catalog is hand-written* and needs validation against real apps. `catalogVersion` is stored with every result.
- **التغطية (`coverage`)**: كل تطبيق يُصنَّف `complete` / `partial` (تخطّى الماسح بعض ملفات DEX) / `no_code` / `failed`. «لا تطابق» لا تعني شيئًا إلا إن كانت التغطية `complete`.
  *Every app has a `coverage` state. "No match" means little unless it is `complete`.*
- **الفئات ليست أسبابًا**: `play_license` أثر مكتبة (PairIP/LVL) لا دليل على أن الترخيص يُفرض؛ `sign_in` يشمل Firebase Auth وFIDO؛ `integrity` يشمل App Check.
  *Categories are traces, not causes.*
- **صيغة DEX**: تُقبل الإصدارات 035–041؛ حاويات 041 متعددة الملفات المنطقية تُرفض وتظهر كتغطية جزئية.
  *DEX versions 035–041 are read; multi-logical-DEX v41 containers are refused and show up as partial coverage.*

## التصدير والخصوصية / Export and privacy

التصدير يدوي فقط، مع معاينة كاملة قبل الحفظ.
Export is manual only, with a full preview before saving.

- **افتراضيًا:** تقرير مُجمَّع دون أسماء تطبيقات، فيه:
  *Default:* an aggregate report with no app names, containing:
  - عدد التطبيقات لكل فئة (`categories`) / apps per category.
  - عدد التطبيقات التي ليس فيها إلا فئات عامة (`appsWithOnlyGenericCategories`، أي `gms_core` و`firebase_other`)، وهو مقياس «الضوضاء» في التصنيف.
    apps whose only categories are the generic ones (`gms_core`, `firebase_other`), a measure of classification noise.
  - عدد التطبيقات التي تجتمع فيها كل فئتين (`categoryPairs`)، دون ذكر أي تطبيق.
    how many apps have each pair of categories together (`categoryPairs`), without naming any app.
- **اختياريًا:** تضمين أسماء الحزم، لأن قائمة التطبيقات المثبتة معلومة حساسة قد تكشف شيئًا عن صاحب الهاتف.
  *Optional:* include package names, since the list of installed apps is sensitive and can say things about the phone's owner.

لا يضم التقرير طراز الهاتف ولا إصدار النظام ولا أي معرّف جهاز.
The report contains no device model, OS version, or device identifier.

## البناء / Build

المتطلبات: Android Studio حديث (أو JDK 17 مع Android SDK 35).
Requirements: a recent Android Studio (or JDK 17 with Android SDK 35).

افتح المجلد في Android Studio، أو استخدم Gradle 8.9 أو أحدث (لا يضم المستودع Gradle wrapper بعد؛ يمكنك توليده بـ `gradle wrapper`).
Open the folder in Android Studio, or use Gradle 8.9 or newer (the repo has no Gradle wrapper yet; generate one with `gradle wrapper`).

```bash
gradle :core:test          # اختبارات النواة (JVM فقط) / core tests, JVM only
gradle :app:assembleDebug  # يبني التطبيق / builds the app
```

## هيكل المشروع / Layout

```
core/   Kotlin/JVM خالص، قابل للاختبار دون أندرويد
        pure Kotlin/JVM, testable without Android
  GmsCatalog      كتالوج البادئات والفئات / prefix catalog and categories
  DexTypeReader   قارئ خفيف لجدول أنواع DEX / lightweight DEX type-table reader
  ApkScanner      يفتح APK ويجمع النتائج / opens an APK and aggregates results
  DependencyIndex مؤشر التبعية عبر التطبيقات / dependency index across apps
  ReportBuilder   تقرير JSON للتصدير / JSON report for export
app/    تطبيق أندرويد (واجهة، Room، تقدم المسح)
        Android app (UI, Room, scan progress)
```

التطبيق نفسه لا يعتمد على أي مكتبة من Google Play services أو Firebase.
The app itself depends on no Google Play services or Firebase library.

## الترخيص / License

Apache License 2.0 — انظر [LICENSE](LICENSE).
