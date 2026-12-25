# Shizuku v13 creates this Binder implementation in another process using
# ClassLoader + getConstructor(Context). It is not an Android manifest Service.
# Keep only this entry point; Binder overrides and their callees remain optimizable.
# https://github.com/RikkaApps/Shizuku-API/blob/master/demo/src/main/java/rikka/shizuku/demo/service/UserService.java
-keep,allowoptimization class dev.galaxy.toolbox.diagnostics.DiagnosticUserService {
    public <init>(android.content.Context);
}

# Manifest components / RemoteViews resources are rooted by AGP/AAPT. Shizuku's
# BinderContainer Parcelable rules and AndroidX rules come from their dependencies.
# Do not blanket-keep Compose, Backdrop or all application classes.
