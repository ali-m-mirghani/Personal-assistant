# إصدار نسخة موقَّعة

## مرة واحدة: المفتاح
على حاسوبك (أو Termux مع حزمة openjdk-17):

    keytool -genkeypair -v -keystore anvo-release.keystore -alias anvo -keyalg RSA -keysize 4096 -validity 10000
    base64 -w0 anvo-release.keystore > anvo-release.b64

ثم في GitHub: Settings ← Secrets and variables ← Actions، أضف:

| السر | القيمة |
| --- | --- |
| ANVO_KEYSTORE_BASE64 | محتوى anvo-release.b64 |
| ANVO_KEYSTORE_PASSWORD | كلمة مرور المخزن |
| ANVO_KEY_ALIAS | anvo |
| ANVO_KEY_PASSWORD | كلمة مرور المفتاح (في PKCS12 هي نفسها كلمة مرور المخزن) |

**احفظ ملف المفتاح وكلمات المرور خارج GitHub أيضاً.** لا ترفع الملف إلى المستودع. إن ضاع فلن يمكن تحديث التطبيق المثبَّت.

## الانتقال من نسخة debug، أو تغيير المفتاح
أندرويد يرفض تحديث تطبيق بمفتاح مختلف، فيلزم حذفه وإعادة تثبيته، والحذف يمسح بياناته:

1. الإعدادات ← النسخ الاحتياطي: أنشئ نسخة، وتأكد أن الملف خارج التطبيق.
2. النسخة لا تشمل المفاتيح (API) ولا الإعدادات ولا النماذج ولا ملف مراقبة الصفحات. دوّن ما تحتاج إليه.
3. احذف التطبيق، ثم ثبّت نسخة release.
4. استعد النسخة، ثم أعد إدخال المفاتيح والإعدادات وتنزيل النماذج.

## كل إصدار
1. ارفع versionName وversionCode في app/build.gradle.kts.
2. أضف قسماً `## <versionName>` في CHANGELOG.md.
3. Actions ← Release APK ← Run workflow (أو ادفع وسماً `v<versionName>`).

زر «تحقق من التحديث» في «حول التطبيق» يقرأ آخر Release دون رمز دخول، فلا يعمل مع مستودع خاص.
