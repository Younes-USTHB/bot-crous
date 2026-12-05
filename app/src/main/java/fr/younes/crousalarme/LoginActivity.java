package fr.younes.crousalarme;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;

/**
 * Connexion facultative au site du CROUS : tu te connectes sur la vraie page officielle,
 * l'appli garde seulement les cookies de session pour voir toutes les offres.
 * Ton mot de passe n'est jamais lu ni stocké par l'appli.
 */
public class LoginActivity extends Activity {

    private static final String LOGIN_URL = "https://trouverunlogement.lescrous.fr/mse/discovery/connect";

    private WebView web;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        Button done = new Button(this);
        done.setText("Terminé (je suis connecté)");
        done.setOnClickListener(v -> {
            CookieManager.getInstance().flush();
            finish();
        });
        root.addView(done, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        web = new WebView(this);
        cm.setAcceptThirdPartyCookies(web, true);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        root.addView(web, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        web.loadUrl(LOGIN_URL);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            CookieManager.getInstance().flush();
            super.onBackPressed();
        }
    }
}
