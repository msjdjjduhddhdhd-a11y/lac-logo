package local.lacmods.api;

public interface LacPlugin {
    void onStart(PluginContext context);
    void onStop();
}
