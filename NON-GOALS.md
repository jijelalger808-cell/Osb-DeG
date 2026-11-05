# NON-GOALS — OSB Scanner & OSB CrashTracer

ما لا يفعله هذا المشروع، وما لا يعد به. هذه الالتزامات تُكتب قبل أي كود، وأي تعديل عليها يتم علنًا في سجل الـ commits.

What this project will not do, and what it does not promise. These commitments are written before any code, and any change to them is made publicly in the commit history.

---

1. لا ينتحل المشروع حزمة `com.google.android.gms` ولا توقيعها، ولا يدّعي أنه خدمات Google.
   The project does not impersonate the `com.google.android.gms` package or its signature, and does not claim to be Google services.

2. لا تزييف لـ Play Integrity أو SafetyNet.
   No spoofing of Play Integrity or SafetyNet.

3. لا اعتراض ولا تخزين لتوكنات Google OAuth.
   No interception or storage of Google OAuth tokens.

4. لا حقن كود في تطبيقات مغلقة (لا Xposed ولا Frida).
   No code injection into closed-source apps (no Xposed, no Frida).

5. تطبيقات البنوك وأي تطبيق يشترط Play Integrity خارج النطاق. لا يعد المشروع بتشغيلها.
   Banking apps, and any app that requires Play Integrity, are out of scope. The project does not promise to make them work.

6. أي تعديل على تطبيق يتم بيد مطوره أو بعمل علني على نسخ مفتوحة المصدر منه.
   Any change to an app is made by its own developer, or openly on open-source versions of it.

7. الماسح يعمل محليًا، ولا يرفع شيئًا افتراضيًا، ولا يقرأ بيانات أو محتوى التطبيقات.
   The scanner works locally, uploads nothing by default, and does not read apps' data or content.

8. لا استخدام لواجهات Google الخاصة ولا إعادة توزيع لملفات Google الثنائية.
   No use of Google's private interfaces and no redistribution of Google binaries.

9. لا تُبنى قرارات المشروع على بيانات مختلقة. كل رقم يُنشر يجب أن يكون من مسح حقيقي قابل للتحقق.
   Project decisions are not built on invented data. Every published number must come from a real, verifiable scan.

---

## ملاحظات تفسيرية / Interpretation notes

- **نتائج الماسح اعتماد محتمل لا تشخيص.** وجود مكتبة Google داخل تطبيق لا يعني أن التطبيق سيتعطل بدونها.
  Scanner results show *possible dependency*, not a diagnosis. A Google library being present in an app does not mean the app breaks without it.
- **لا بديل لتسجيل الدخول بحساب Google.** يحتاج خوادم Google نفسها، ولن نبني ما يوهم بغير ذلك.
  There is no replacement for Sign in with Google. It needs Google's own servers, and we will not build anything that implies otherwise.
