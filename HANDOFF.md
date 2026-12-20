# HANDOFF

- اسم الحزمة المعتمد مبدئياً: com.personal.assistant (يغيّره المستخدم قبل المرحلة 1 إن شاء).
- الإصدارات: AGP 8.5.2، Kotlin 1.9.24، Compose compiler 1.5.14، Compose BOM 2024.06.00، Gradle 8.7، JDK 17 (كلها في gradle/libs.versions.toml وbuild.yml).
- قرار: build.yml في المرحلة 0 بلا NDK وsubmodules؛ تُضاف في المرحلة 8 (القسم 8).
- قرار: Gradle Wrapper يُولَّد في CI ويُرفع artifact باسم gradle-wrapper ليلتزم به المستخدم في المستودع.
- لم يُتحقق من البناء محلياً (لا شبكة في بيئة الوكيل). التحقق عبر CI فقط.

## الخطوة التالية
1. المستخدم: رفع المشروع إلى مستودع GitHub (فرع main) وتشغيل Build APK.
2. إن نجح: تنزيل artifact باسم gradle-wrapper والالتزام به، ثم بدء المرحلة 1 (أول ملف: app/src/main/java/com/personal/assistant/ai/LLMBackend.kt).
3. إن فشل: تُرسَل سجلات CI للوكيل لإصلاح السبب الجذري.
