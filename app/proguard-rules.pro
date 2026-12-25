# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in /Users/nicholasrout/Library/Android/sdk/tools/proguard/proguard-android.txt
# You can edit the include path and order by changing the proguardFiles
# directive in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Add any project specific keep options here:

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Shrinking only: names stay, so crash reports can be read and everything found by name still is
-dontobfuscate
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Sugar ORM makes its tables from the model classes' own field names
-keep class com.orm.** { *; }
-keep class nickrout.lenslauncher.model.** { *; }
-keepclassmembers class * extends com.orm.SugarRecord { *; }

# ButterKnife finds its generated classes by name
-keep class nickrout.lenslauncher.**_ViewBinding { *; }
-keepclasseswithmembernames class * { @butterknife.* <fields>; }
-keepclasseswithmembernames class * { @butterknife.* <methods>; }
