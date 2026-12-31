# Правила для релиза. Правило JNI для io.github.yinvoker.foxlet.NativeBridge
# поставляется внутри AAR (consumer rules), здесь его не дублируем.

# Сохраняем номера строк для читаемых стек-трейсов в отчётах об ошибках.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
