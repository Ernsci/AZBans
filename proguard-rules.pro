# AZBans ProGuard rules.
# Optional Hikari dependencies (metrics) are not on the classpath.
-ignorewarnings
-dontwarn com.codahale.metrics.**
# Shaded libraries are not renamed: keep everything under libs untouched.
-keep class me.eren.azbans.libs.** { *; }
-keepattributes InnerClasses, EnclosingMethod
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations
-keepattributes AnnotationDefault,Record,PermittedSubclasses

# Plugin entry point: called by the server by name.
-keep class me.eren.azbans.AZBansPlugin { *; }

# Event handlers are discovered via the @EventHandler annotation at runtime.
-keepclasseswithmembers class * implements org.bukkit.event.Listener {
  @org.bukkit.event.EventHandler <methods>;
}

# Custom event classes and their static getHandlerList() are called by Bukkit reflection.
-keep class * extends org.bukkit.event.Event { *; }
-keepclassmembers class * extends org.bukkit.event.Event {
  public static org.bukkit.event.HandlerList getHandlerList();
}

# Public API + events are referenced by other plugins via the services manager.
-keep interface me.eren.azbans.api.** { *; }
-keep class me.eren.azbans.api.** { *; }
-keep class me.eren.azbans.event.** { *; }
# API signatures expose these types; other plugins call their accessors by name.
-keep class me.eren.azbans.model.** { *; }

# DB rows are mapped via Enum.valueOf(String) — enum constant names must survive.
-keep enum me.eren.azbans.** { *; }

# Gson tree API is used for license-token JSON. Only keep what the client reads.
