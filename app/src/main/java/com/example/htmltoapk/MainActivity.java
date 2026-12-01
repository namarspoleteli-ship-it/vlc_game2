package com.example.htmltoapk;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;

public class MainActivity extends Activity {
    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;
    private static final int FILE_CHOOSER_REQ = 1001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        setContentView(webView);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setBuiltInZoomControls(false);
        s.setDatabaseEnabled(true);

        // Нативный мост для сохранения Blob/файлов из JS в папку Загрузки Android
        webView.addJavascriptInterface(new BlobDownloadBridge(), "AndroidBlobBridge");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                // Перехват blob:-ссылок <a download="..." href="blob:...">
                String hookJs = "(function(){" +
                    "if(window.__androidBlobHooked)return; window.__androidBlobHooked=true;" +
                    "const origClick=HTMLAnchorElement.prototype.click;" +
                    "HTMLAnchorElement.prototype.click=function(){" +
                    "  if(this.href && this.href.startsWith('blob:')){" +
                    "    const fname=this.download||'download.bin';" +
                    "    fetch(this.href).then(r=>r.blob()).then(b=>{" +
                    "      const fr=new FileReader();" +
                    "      fr.onloadend=()=>AndroidBlobBridge.saveBase64File(fr.result, fname);" +
                    "      fr.readAsDataURL(b);" +
                    "    }); return;" +
                    "  }" +
                    "  return origClick.apply(this, arguments);" +
                    "};" +
                    "})();";
                view.evaluateJavascript(hookJs, null);
            }
        });

        // Поддержка <input type="file"> для загрузки файлов и изображений
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView wv, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;
                Intent intent = params.createIntent();
                try {
                    startActivityForResult(intent, FILE_CHOOSER_REQ);
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }
        });

        webView.loadUrl("file:///android_asset/www/index.html");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == FILE_CHOOSER_REQ && filePathCallback != null) {
            Uri[] results = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    public class BlobDownloadBridge {
        @JavascriptInterface
        public void saveBase64File(String dataUrl, String fileName) {
            try {
                String base64 = dataUrl.substring(dataUrl.indexOf(",") + 1);
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dir.exists()) dir.mkdirs();
                File outFile = new File(dir, fileName);
                try (FileOutputStream fos = new FileOutputStream(outFile)) {
                    fos.write(bytes);
                }
                runOnUiThread(() -> Toast.makeText(MainActivity.this,
                    "Сохранено в Загрузки: " + fileName, Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this,
                    "Ошибка сохранения: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }
    }
}