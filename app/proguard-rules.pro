# Keep model classes for Gson & Retrofit
-keepclassmembers class com.example.mainpage.ui.dashboard.MainActivity$WeatherResponse** { *; }
-keepclassmembers class com.example.mainpage.ui.dashboard.MainActivity$ForecastResponse** { *; }
-keepclassmembers class com.example.mainpage.data.model.HistoryRecord { *; }
-keepclassmembers class com.example.mainpage.data.model.EvacuationCenter { *; }

# Keep Retrofit interface methods and annotations
-keepclassmembers interface com.example.mainpage.ui.dashboard.MainActivity$WeatherService { *; }

# Preserve line numbers for stack traces
-keepattributes SourceFile,LineNumberTable
