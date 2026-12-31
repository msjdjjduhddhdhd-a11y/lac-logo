package local.lacmods.api;

import android.app.Activity;
import android.os.Handler;
import java.io.File;

public interface PluginContext {
    Activity activity();
    File dataDirectory();
    void log(String message);
    Handler mainHandler();
    void toast(String message);
}
