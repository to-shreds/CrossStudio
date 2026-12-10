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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;

/** The solver has its own origin and offline database, separate from constructor projects. */
public final class SolvingActivity extends Activity {
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private WebView web;
    private JSONObject routes;
    private ValueCallback<Uri[]> pendingFile;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try (InputStream stream = getAssets().open("solving/routes.json")) {
            routes = new JSONObject(new String(bytes(stream), StandardCharsets.UTF_8));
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
    private WebResourceResponse source(Uri uri) throws Exception {
        String name=uri.getQueryParameter("route"), arg=uri.getQueryParameter("arg");
        JSONObject spec=name==null?null:routes.optJSONObject(name);
        if (spec==null || arg==null || arg.length()>160 || !arg.matches(spec.getString("arg"))) return error(400);
        String encoded=URLEncoder.encode(arg,"UTF-8").replace("+","%20");
        URL target=new URL(spec.getString("template").replace("{}",encoded));
        HttpURLConnection http=(HttpURLConnection)target.openConnection();
        try {
            http.setInstanceFollowRedirects(false);
            http.setConnectTimeout(8000); http.setReadTimeout(12000);
            http.setRequestProperty("User-Agent","CrossStudio/1.2 (personal crossword solving)");
            int status=http.getResponseCode();
            if (status!=200) return error(status>=400 && status<600 ? status : 502);
            if (http.getContentLengthLong()>MAX_BYTES) return error(413);
            Map<String,String> headers=new HashMap<>();
            String pages=http.getHeaderField("X-WP-TotalPages");
            if(pages!=null && pages.matches("[0-9]+")) headers.put("X-WP-TotalPages",pages);
            headers.put("Cache-Control","no-store");
            try(InputStream input=http.getInputStream()) {
                String mime = name.endsWith("-file") || "beq-legacy".equals(name) ? "application/octet-stream" :
                    "greene-index".equals(name) ? "text/plain" : "application/json";
                return new WebResourceResponse(mime,
                    null,200,"OK",headers,new ByteArrayInputStream(bytes(input)));
            }
        } finally { http.disconnect(); }
    }
    private static byte[] bytes(InputStream in) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192]; int n;
        while ((n=in.read(buffer))!=-1) {
            if(out.size()+n>MAX_BYTES) throw new IOException("Puzzle source response too large");
            out.write(buffer,0,n);
        }
        return out.toByteArray();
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
