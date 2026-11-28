# تطبيق دار كنوز (Android)

## التشغيل
1. ثبّت Android Studio (آخر إصدار).
2. File ← Open ← اختر مجلد KonouzApp، وانتظر انتهاء Gradle Sync.
3. شغّل التطبيق على هاتفك (USB debugging) أو على المحاكي.

## النشر على Google Play
Build ← Generate Signed Bundle / APK ← Android App Bundle ← أنشئ مفتاح توقيع واحتفظ به في مكان آمن.

## التخصيص
- اللون: app/src/main/res/values/colors.xml
- الاسم: values/strings.xml
- الأقسام وروابطها: MainActivity.kt (CATEGORIES)
- معرّف التطبيق: applicationId في app/build.gradle.kts

## الميزات الأصلية (الإصدار 1.1)
- شاشة بداية بلون الهوية وأيقونة التطبيق.
- زر مشاركة يظهر في صفحات الكتب والأقسام ويشارك العنوان والرابط.
- إشعارات «كتب جديدة»: انظر README_FIREBASE_AR.md
