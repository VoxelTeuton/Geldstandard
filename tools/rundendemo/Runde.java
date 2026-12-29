package de.teutonstudio.rundendemo;

import android.app.Activity;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.WindowInsets;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.window.OnBackInvokedDispatcher;
import android.widget.FrameLayout;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Offline-Vorschau ohne Spielzugriff, Netzwerk oder JavaScript-Schnittstelle zur App. */
public final class Runde extends Activity {
    private WebView ansicht;

    @Override public void onCreate(Bundle zustand) {
        super.onCreate(zustand);
        FrameLayout rahmen = new FrameLayout(this);
        rahmen.setBackgroundColor(0xff103a32);
        rahmen.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets rand = insets.getInsets(WindowInsets.Type.systemBars() |
                    WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(rand.left, rand.top, rand.right, rand.bottom);
            return WindowInsets.CONSUMED;
        });
        ansicht = new WebView(this);
        WebSettings einstellungen = ansicht.getSettings();
        einstellungen.setBlockNetworkLoads(true);
        einstellungen.setAllowFileAccess(false);
        einstellungen.setAllowContentAccess(false);
        einstellungen.setJavaScriptEnabled(true);
        rahmen.addView(ansicht);
        setContentView(rahmen);
        try (InputStream seite = getAssets().open("runde.html")) {
            String html = new String(seite.readAllBytes(), StandardCharsets.UTF_8);
            ansicht.loadDataWithBaseURL("https://runde.invalid/", html, "text/html", "UTF-8", null);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> ansicht.evaluateJavascript(
                        "(() => {const s=document.querySelector('.rb');" +
                        "const b=s.querySelector('[data-do=vergleich]') || s.querySelector('[data-do=zeigen]');" +
                        "if(!b) return false; b.click();return true})()",
                        erledigt -> { if (!"true".equals(erledigt)) finish(); }));
    }

    @Override protected void onDestroy() {
        ansicht.destroy();
        super.onDestroy();
    }
}
