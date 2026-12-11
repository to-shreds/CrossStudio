package com.jon.crosswordstudio;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Collections;

/** The solver has its own origin and offline database, separate from constructor projects. */
public final class SolvingActivity extends Activity {
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private WebView web;
    private SolveSource sources;
    private ValueCallback<Uri[]> pendingFile;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try (InputStream stream = getAssets().open("solving/routes.json")) {
            sources = SolveSource.read(stream);
        } catch (Exception error) { throw new IllegalStateException("Missing solving source registry",error); }
        web = new WebView(this);
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
            WebView.setWebContentsDebuggingEnabled(true);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (!"GET".equals(request.getMethod()) || !"https".equals(uri.getScheme()) ||
                    !"appassets.androidplatform.net".equals(uri.getAuthority())) return error(403);
                String path = uri.getPath();
                try {
                    if ("/api/solve-source".equals(path)) return source(uri);
                    if (path == null || !path.matches("/solving/[a-z]+\\.(html|js|css)")) return error(404);
                    String type = path.endsWith(".html") ? "text/html" : path.endsWith(".js") ? "application/javascript" : "text/css";
                    return new WebResourceResponse(type,"UTF-8",getAssets().open(path.substring(1)));
                } catch (Exception unavailable) { return error(502); }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (pendingFile != null) pendingFile.onReceiveValue(null);
                pendingFile = callback;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                try { startActivityForResult(intent,1); }
                catch (android.content.ActivityNotFoundException missing) { pendingFile.onReceiveValue(null); pendingFile=null; }
                return true;
            }
        });
        setContentView(web);
        web.loadUrl(ORIGIN+"/solving/index.html");
    }
    private WebResourceResponse source(Uri uri) {
        SolveSource.Result result = sources.fetch(uri.getQueryParameter("route"), uri.getQueryParameter("arg"));
        if (result.status != 200) return error(result.status);
        return new WebResourceResponse(result.mime, null, 200, "OK", result.headers, new ByteArrayInputStream(result.body));
    }
    private static WebResourceResponse error(int status) {
        return new WebResourceResponse("text/plain","UTF-8",status,"Source unavailable",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==1 && pendingFile!=null) {
            Uri uri=result==RESULT_OK && data!=null?data.getData():null;
            pendingFile.onReceiveValue(uri!=null && "content".equals(uri.getScheme())?new Uri[]{uri}:null);
            pendingFile=null;
        }
    }
    @Override protected void onDestroy() {
        if(pendingFile!=null) pendingFile.onReceiveValue(null);
        web.destroy();
        super.onDestroy();
    }
}
