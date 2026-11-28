# تفعيل إشعارات «كتب جديدة» (Firebase)

التطبيق يعمل بدون هذه الخطوات، لكن الإشعارات لن تصل إلا بعد تنفيذها.

## الإعداد (مرة واحدة)
1. افتح console.firebase.google.com وأنشئ مشروعًا جديدًا (اسمه مثلًا Konouz).
2. اضغط أيقونة Android لإضافة تطبيق، واكتب اسم الحزمة بالضبط: `com.kkonouz.store`
3. نزّل الملف `google-services.json`.
4. انسخه إلى المجلد `KonouzApp/app/` (بجوار app/build.gradle.kts).
5. في Android Studio اضغط Sync Now ثم شغّل التطبيق من جديد.

## إرسال إشعار عند نزول كتاب جديد
1. في Firebase: Messaging (أو Cloud Messaging) ← **New campaign** ← **Notifications**.
2. اكتب العنوان والنص، مثلًا: «وصل حديثًا: عنوان الكتاب».
3. في Target اختر التطبيق (Konouz)، أو اختر **Topic** واكتب `new_books`.
4. لفتح صفحة الكتاب عند الضغط على الإشعار: في الخطوة الأخيرة **Additional options ← Custom data**
   أضف المفتاح `url` وقيمته رابط صفحة الكتاب على موقعك (يجب أن يبدأ بـ https://kkonouz.com).
5. اضغط Review ثم Publish.

## ملاحظات للنشر على Google Play
- Firebase Messaging يستخدم معرّفًا للجهاز. صرّح بذلك في نموذج **Data safety** وأضفه إلى سياسة الخصوصية.
- على Android 13 فما فوق يطلب التطبيق إذن الإشعارات عند أول تشغيل.
