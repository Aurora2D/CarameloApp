# Tink usa protobuf-lite por reflexão
-keep class com.google.crypto.tink.proto.** { *; }
-keep class com.google.crypto.tink.shaded.protobuf.** { *; }
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
