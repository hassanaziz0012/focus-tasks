# Room, WorkManager, Glance, Compose and kotlinx.serialization ship their own rules. These cover the rest.

# Readable crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Type-safe navigation looks up serializers of destinations by class.
-keep,allowoptimization class * implements app.focustasks.core.nav.Dest { *; }
-keepclassmembers class app.focustasks.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# Enum names are stored in the database, in settings and in backups.
-keepclassmembers enum app.focustasks.** { *; }

# Glance runs action callbacks by class name.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { <init>(); }
