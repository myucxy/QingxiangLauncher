# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.qingxiang.launcher.**$$serializer { *; }
-keepclassmembers class com.qingxiang.launcher.** {
    *** Companion;
}
-keepclasseswithmembers class com.qingxiang.launcher.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room entities & DAOs
-keep class com.qingxiang.launcher.data.db.** { *; }

# Keep Android components declared in Manifest
-keep class com.qingxiang.launcher.core.guard.dpc.QingxiangDeviceAdminReceiver { *; }
-keep class com.qingxiang.launcher.core.accessibility.QingxiangAccessibilityService { *; }
-keep class com.qingxiang.launcher.core.call.WeChatCallNotificationListener { *; }
-keep class com.qingxiang.launcher.core.call.IncomingCallReceiver { *; }
-keep class com.qingxiang.launcher.core.guard.MaintenanceBootReceiver { *; }
-keep class com.qingxiang.launcher.core.guard.MaintenanceRelockWorker { *; }
