# Нативные методы Tesseract привязаны к полному имени класса: переименование ломает JNI.
-keep class com.googlecode.tesseract.android.** { *; }
