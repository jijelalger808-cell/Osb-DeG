# OSB — STATE (يُحدَّث بعد كل مرحلة / update after each milestone)
آخر تحديث / Updated: 2026-12-05
المصدر الأساسي / Primary repo: https://gitlab.com/Walkerrrrr/osb-scanner (فرع main؛ CI على GitLab)

## القاعدة / Principle
OSB = أدلة + تمكين المطوّر، وليس اعتراضًا لوقت التشغيل. لا microG، لا انتحال GMS، لا تجاوز Play Integrity/الترخيص، لا حقن في تطبيقات مغلقة (NON-GOALS).
OSB = evidence + developer enablement, never runtime interposition.

## ما أُثبت / Proven
- Kimi: `com.pairip.licensecheck` لا يربط `ILicensingService` ثم `LicenseActivity` غير موجود → انهيار ~6ث (سجل حقيقي، 2026-11-22).
- تطبيقات تعمل رغم حجم push كبير (Ooredoo، Djezzy، MEXC، Qwen، Alibaba) → وجود المكتبة ≠ فشل.
- الماسح: 54 اختبارًا ناجحًا (core)؛ catalog v2؛ report v3؛ app لم تُبنَ بعد بعد M0 (يبنيها CI).

## ما لم يُثبت / Unproven
- بريدي موب: بوابة ProviderInstaller فرضية من فحص ساكن. `onProviderInstallFailed` غير قاتل بحسب وثائق Google. تقرير PrivSec (2025-03) لا يعزل غياب المتجر. هاتف المستخدم مجذّر (Magisk): كشف الجذر احتمال منافس. المطلوب: سجل واحد.
- PairIP: الأعراض في البلاغات متنوعة (نافذة / خروج صامت) → ليست بصمة لغياب المتجر. Grok Bot/Coursera/Manus بلا سجل.
- تسجيل الدخول بـ Google عبر المتصفح بلا GMS: custom URI scheme لم يعد مدعومًا لعملاء Android (وثيقة رسمية). ما لم يثبت: هل تعمل العودة من المتصفح إلى التطبيق (loopback / App Links / مخطط مخصص) على الروم؟ (Return Lab يحسم.)
- Proton: لا مزوّد OIDC عام. SimpleLogin لا يقبل عملاء جددًا. مسار أبيض فعلي لهاتفك: passkeys عبر Proton Pass.
- Play Billing: لا رمز مضمون عند غياب المتجر؛ لا دليل على عمل فوترة بديلة بلا متجر.

## المراحل / Milestones
- M0 ✅ تغطية (complete/partial/no_code/failed) + إصدارات DEX 035–041 + catalog v2 + report v3 + CI.
- M1 ⏳ تقرير بريدي موب للناشر (يحتاج `baridi-diag.txt`).
- M2 🔧 صُحّح: وثيقة Google (2026-11-19) تقول «Custom URI schemes are no longer supported on Android» وloopback مهمَل لعملاء Android → مسار عميل Android + AppAuth ميت. `sample-auth` صار «Return Lab»: يختبر loopback (RFC 8252) والعودة بمخطط مخصص بلا حساب ولا خادم. Google عبر المتصفح لتطبيق أصلي = عميل Web + إعادة توجيه HTTPS (App Links) + تبادل الرمز على خادم المطوّر.
- M3 ⏳ Auth Kit v0 (إن نجحت M2).
- M4 ⏳ دليل «تطبيق يعمل بدون GMS».

## قواعد / Rules
core بلا Android · catalog مصدر وحيد · الماسح بلا INTERNET · كل ادعاء بدرجة دليل · نتائج = «آثار ساكنة».
