# Keep readable stack traces in crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Navigation resolves enum route arguments with Class.forName(<serial name>), so our enums
# must keep their names (and constants) or the app fails building its navigation graph.
-keep enum com.frameflow.studio.** { *; }
