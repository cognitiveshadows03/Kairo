# Keep Shizuku / hidden API classes used via reflection.
-keep class rikka.shizuku.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-keep class com.android.internal.telephony.ITelephony { *; }

# The fake TelephonyManager subclass is instantiated normally, but keep it safe.
-keep class com.example.fakesim.model.FakeTelephonyManager { *; }
