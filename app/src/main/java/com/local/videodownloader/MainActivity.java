package com.local.videodownloader;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.ui.PlayerView;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {

    private static final int STORAGE_PERMISSION_CODE = 101;
    private static final String SUBFOLDER = "VideoDownloader";
    private static final String MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";

    private static final Pattern AD_URL_PATTERN = Pattern.compile(
            "(doubleclick|googlesyndication|googleadservices|exoclick|trafficjunky|juicyads|"
                    + "adserver|adservice|adsystem|popads|propeller|tsyndicate|realsrv|vast|"
                    + "vpaid|preroll|pre-roll|midroll|postroll|advert|1xbet|melbet|mostbet|"
                    + "chaturbate|stripchat|livejasmin|bongacams|/ads/|/ad/|ad_video|advideo)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern STATIC_NON_MEDIA_PATTERN = Pattern.compile(
            "\\.(jpg|jpeg|png|gif|webp|svg|css|js|ico|woff2?|ttf|otf|eot|vtt|srt|map)(\\?|$)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SEGMENT_ONLY_PATTERN = Pattern.compile(
            "(\\.(ts|m4s|m4a|aac|mp3)(\\?|$)|/(seg|segment|chunk|frag)[-_]?\\d+)",
            Pattern.CASE_INSENSITIVE
    );

    private static final String JS_SNIFFER_HOOK =
            "(function(){"
                    + "if(!window.__vdHooked){"
                    + "  window.__vdHooked=true;"
                    + "  function report(u,t,poster){"
                    + "    try{"
                    + "      if(!u||typeof u!=='string')return;"
                    + "      if(u.indexOf('blob:')===0||u.indexOf('data:')===0)return;"
                    + "      if(u.indexOf('//')===0)u=location.protocol+u;"
                    + "      if(u.indexOf('/')===0)u=location.origin+u;"
                    + "      if(!/^https?:\\/\\//i.test(u))return;"
                    + "      if(window.AndroidSniffer){window.AndroidSniffer.onStreamDetected(u,t||'AUTO',location.href,poster||'');}"
                    + "    }catch(e){}"
                    + "  }"
                    + "  function scanDoc(doc){"
                    + "    try{"
                    + "      var vids=doc.querySelectorAll('video,source');"
                    + "      for(var i=0;i<vids.length;i++){"
                    + "        var el=vids[i];"
                    + "        var p=(el.tagName==='VIDEO'&&el.poster)?el.poster:'';"
                    + "        if(el.currentSrc)report(el.currentSrc,'VIDEO',p);"
                    + "        if(el.src)report(el.src,'VIDEO',p);"
                    + "      }"
                    + "    }catch(e){}"
                    + "  }"
                    + "  window.__vdScan=function(){"
                    + "    try{"
                    + "      scanDoc(document);"
                    + "      if(window.jwplayer){"
                    + "        try{"
                    + "          var pl=window.jwplayer().getPlaylist();"
                    + "          if(pl&&pl.length){"
                    + "            for(var pi=0;pi<pl.length;pi++){"
                    + "              var item=pl[pi];var im=item.image||'';"
                    + "              if(item.file)report(item.file,'AUTO',im);"
                    + "              if(item.sources){for(var si=0;si<item.sources.length;si++){if(item.sources[si].file)report(item.sources[si].file,'AUTO',im);}}"
                    + "            }"
                    + "          }"
                    + "        }catch(e){}"
                    + "      }"
                    + "      if(window.videojs&&window.videojs.getAllPlayers){"
                    + "        try{"
                    + "          var vps=window.videojs.getAllPlayers();"
                    + "          for(var vi=0;vi<vps.length;vi++){"
                    + "            if(vps[vi].currentSrc)report(vps[vi].currentSrc(),'VIDEO',vps[vi].poster?vps[vi].poster():'');"
                    + "          }"
                    + "        }catch(e){}"
                    + "      }"
                    + "      if(performance&&performance.getEntriesByType){"
                    + "        var res=performance.getEntriesByType('resource');"
                    + "        for(var j=0;j<res.length;j++){"
                    + "          var n=res[j].name||'';"
                    + "          var it=res[j].initiatorType||'';"
                    + "          if(/\\.(m3u8|mp4|webm|mkv|mov|m4v)(\\?|$)/i.test(n)||/get_file|videoplayback|fbcdn\\.net|cdninstagram|tiktokcdn|master|playlist|chunklist/i.test(n)||it==='video'||it==='media'){"
                    + "            report(n,'AUTO','');"
                    + "          }"
                    + "        }"
                    + "      }"
                    + "      var frames=document.querySelectorAll('iframe');"
                    + "      for(var k=0;k<frames.length;k++){"
                    + "        try{if(frames[k].contentDocument)scanDoc(frames[k].contentDocument);}catch(e){}"
                    + "      }"
                    + "    }catch(e){}"
                    + "  };"
                    + "  var evts=['play','playing','loadedmetadata','loadstart','durationchange','canplay','ended'];"
                    + "  for(var ei=0;ei<evts.length;ei++){"
                    + "    document.addEventListener(evts[ei],function(ev){"
                    + "      var t=ev.target;"
                    + "      if(t&&(t.tagName==='VIDEO'||t.tagName==='SOURCE')){"
                    + "        var p=(t.tagName==='VIDEO'&&t.poster)?t.poster:'';"
                    + "        if(t.currentSrc)report(t.currentSrc,'VIDEO',p);"
                    + "        if(t.src)report(t.src,'VIDEO',p);"
                    + "      }"
                    + "      setTimeout(window.__vdScan,400);"
                    + "    },true);"
                    + "  }"
                    + "  var origFetch=window.fetch;"
                    + "  if(origFetch){"
                    + "    window.fetch=function(input,init){"
                    + "      var reqUrl=(typeof input==='string')?input:(input&&input.url?input.url:'');"
                    + "      return origFetch.apply(this,arguments).then(function(resp){"
                    + "        try{"
                    + "          var finalU=resp.url||reqUrl;"
                    + "          var ct=(resp.headers&&resp.headers.get('content-type'))||'';"
                    + "          if(/mpegurl/i.test(ct)){report(finalU,'HLS','');}"
                    + "          else if(/video\\//i.test(ct)){report(finalU,'VIDEO','');}"
                    + "          else if(/\\.(m3u8|mp4|webm)(\\?|$)/i.test(finalU)){report(finalU,'AUTO','');}"
                    + "          else if(/text|json|octet-stream|application\\/vnd/i.test(ct)||ct===''){"
                    + "            resp.clone().text().then(function(txt){"
                    + "              if(txt&&txt.trim().indexOf('#EXTM3U')===0&&(txt.indexOf('#EXTINF')!==-1||txt.indexOf('#EXT-X-STREAM-INF')!==-1)){"
                    + "                report(finalU,'HLS','');"
                    + "              }"
                    + "            }).catch(function(){});"
                    + "          }"
                    + "        }catch(e){}"
                    + "        return resp;"
                    + "      });"
                    + "    };"
                    + "  }"
                    + "  var origOpen=XMLHttpRequest.prototype.open;"
                    + "  var origSend=XMLHttpRequest.prototype.send;"
                    + "  XMLHttpRequest.prototype.open=function(m,u){this.__vdUrl=u;return origOpen.apply(this,arguments);};"
                    + "  XMLHttpRequest.prototype.send=function(){"
                    + "    this.addEventListener('load',function(){"
                    + "      try{"
                    + "        var u=this.responseURL||this.__vdUrl||'';"
                    + "        var ct=(this.getResponseHeader('content-type')||'');"
                    + "        if(/mpegurl/i.test(ct)){report(u,'HLS','');}"
                    + "        else if(/video\\//i.test(ct)){report(u,'VIDEO','');}"
                    + "        else if(this.responseType===''||this.responseType==='text'){"
                    + "          var txt=this.responseText||'';"
                    + "          if(txt.trim().indexOf('#EXTM3U')===0&&(txt.indexOf('#EXTINF')!==-1||txt.indexOf('#EXT-X-STREAM-INF')!==-1)){report(u,'HLS','');}"
                    + "        }"
                    + "      }catch(e){}"
                    + "    });"
                    + "    return origSend.apply(this,arguments);"
                    + "  };"
                    + "}"
                    + "if(window.__vdScan)window.__vdScan();"
                    + "})();";

    private Button updateEngineBtn;
    private TextView engineBadge;
    private EditText urlInput;
    private EditText fileNameInput;
    private EditText refererInput;
    private TextView toggleOptionalBtn;
    private LinearLayout optionalContainer;
    private Button previewBtn;
    private Button findBtn;
    private Button webSnifferBtn;
    private Button cancelBtn;
    private ProgressBar progressBar;
    private TextView statusText;

    private LinearLayout videoPlayerContainer;
    private TextView videoPlayerTitle;
    private Button closeVideoPlayerBtn;
    private PlayerView exoPlayerView;
    private ExoPlayer exoPlayer;

    private LinearLayout snifferContainer;
    private Button scanNowBtn;
    private Button closeSnifferBtn;
    private WebView snifferWebView;

    private LinearLayout detectedSection;
    private TextView detectedTitle;
    private Button clearStreamsBtn;
    private LinearLayout detectedList;

    private Button refreshFilesBtn;
    private LinearLayout downloadedList;

    private final Map<String, VideoCandidate> detectedVideos =
            Collections.synchronizedMap(new LinkedHashMap<>());
    private final Set<String> probedUrls =
            Collections.synchronizedSet(new HashSet<>());

    private final ExecutorService engineExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService downloadExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService probeExecutor = Executors.newFixedThreadPool(4);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelFlag = new AtomicBoolean(false);

    private volatile boolean isDownloading = false;
    private volatile String currentProcessId = "";
    private volatile String activeSnifferUrl = "";
    private LruCache<String, Bitmap> thumbCache;

    private final Runnable periodicScanRunnable = new Runnable() {
        @Override
        public void run() {
            if (snifferContainer.getVisibility() == View.VISIBLE && snifferWebView != null) {
                try {
                    snifferWebView.evaluateJavascript(JS_SNIFFER_HOOK, null);
                } catch (Exception ignored) {
                }
                mainHandler.postDelayed(this, 1800);
            }
        }
    };

    private static class VideoCandidate {
        final String key;
        final String title;
        final String label;
        final String type;
        final String previewVideoUrl;
        final String previewAudioUrl;
        final String downloadSourceUrl;
        final String formatSelector;
        final String referer;
        final String cookie;
        final String userAgent;
        final String thumbnailUrl;
        final boolean fromEngine;
        volatile long durationMs;
        volatile long fileSizeBytes;
        volatile String resolution;
        volatile boolean likelyAd;
        volatile boolean metadataLoaded;

        VideoCandidate(
                String key,
                String title,
                String label,
                String type,
                String previewVideoUrl,
                String previewAudioUrl,
                String downloadSourceUrl,
                String formatSelector,
                String referer,
                String cookie,
                String userAgent,
                String thumbnailUrl,
                boolean fromEngine
        ) {
            this.key = key;
            this.title = title != null ? title : "";
            this.label = label != null ? label : "";
            this.type = type != null ? type : "MP4";
            this.previewVideoUrl = previewVideoUrl != null ? previewVideoUrl : "";
            this.previewAudioUrl = previewAudioUrl != null ? previewAudioUrl : "";
            this.downloadSourceUrl = downloadSourceUrl != null ? downloadSourceUrl : previewVideoUrl;
            this.formatSelector = formatSelector != null ? formatSelector : "";
            this.referer = referer != null ? referer : "";
            this.cookie = cookie != null ? cookie : "";
            this.userAgent = userAgent != null ? userAgent : MOBILE_UA;
            this.thumbnailUrl = thumbnailUrl != null ? thumbnailUrl : "";
            this.fromEngine = fromEngine;
            this.durationMs = -1;
            this.fileSizeBytes = -1;
            this.resolution = "";
            this.likelyAd = !fromEngine && AD_URL_PATTERN.matcher(this.previewVideoUrl).find();
            this.metadataLoaded = fromEngine;
        }
    }

    private static class DownloadedItem {
        final String name;
        final long size;
        final Uri uri;
        final File legacyFile;
        volatile long durationMs = -1;

        DownloadedItem(String name, long size, Uri uri, File legacyFile) {
            this.name = name;
            this.size = size;
            this.uri = uri;
            this.legacyFile = legacyFile;
        }
    }

    private class SnifferBridge {
        @JavascriptInterface
        public void onStreamDetected(String url, String typeHint, String pageUrl, String posterUrl) {
            if (url == null || url.isEmpty()) return;
            String cleaned = stripByteRangeParams(url.trim());
            if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) return;

            boolean confirmedHls = "HLS".equalsIgnoreCase(typeHint);
            boolean confirmedVideo = "VIDEO".equalsIgnoreCase(typeHint) || "MP4".equalsIgnoreCase(typeHint);
            if (!confirmedHls && SEGMENT_ONLY_PATTERN.matcher(cleaned).find()) return;
            if (!confirmedHls && !confirmedVideo && STATIC_NON_MEDIA_PATTERN.matcher(cleaned).find()) return;

            String ref = (pageUrl != null && !pageUrl.isEmpty()) ? pageUrl : activeSnifferUrl;
            String ck = CookieManager.getInstance().getCookie(cleaned);
            if ((ck == null || ck.isEmpty()) && ref != null && !ref.isEmpty()) {
                ck = CookieManager.getInstance().getCookie(ref);
            }

            String resolvedType;
            if (confirmedHls) {
                resolvedType = "HLS";
            } else if ("MP4".equalsIgnoreCase(typeHint)) {
                resolvedType = "MP4";
            } else {
                String classified = classifyMediaUrl(cleaned);
                if (classified != null) {
                    resolvedType = classified;
                } else if (confirmedVideo) {
                    resolvedType = "MP4";
                } else {
                    probeUnknownStreamAsync(cleaned, ref, ck, MOBILE_UA);
                    return;
                }
            }

            addSniffedCandidate(cleaned, resolvedType, ref, ck, MOBILE_UA, posterUrl, -1);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        int cacheSizeKb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 10);
        thumbCache = new LruCache<String, Bitmap>(Math.max(3072, Math.min(cacheSizeKb, 16384))) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };

        bindViews();
        setupExoPlayer();
        setupSnifferWebView();
        setupListeners();
        requestLegacyStorageIfNeeded();
        initEngineInBackground();
        refreshDownloadedList();
    }

    private void bindViews() {
        updateEngineBtn = findViewById(R.id.updateEngineBtn);
        engineBadge = findViewById(R.id.engineBadge);
        urlInput = findViewById(R.id.urlInput);
        fileNameInput = findViewById(R.id.fileNameInput);
        refererInput = findViewById(R.id.refererInput);
        toggleOptionalBtn = findViewById(R.id.toggleOptionalBtn);
        optionalContainer = findViewById(R.id.optionalContainer);
        previewBtn = findViewById(R.id.previewBtn);
        findBtn = findViewById(R.id.findBtn);
        webSnifferBtn = findViewById(R.id.webSnifferBtn);
        cancelBtn = findViewById(R.id.cancelBtn);
        progressBar = findViewById(R.id.progressBar);
        statusText = findViewById(R.id.statusText);

        videoPlayerContainer = findViewById(R.id.videoPlayerContainer);
        videoPlayerTitle = findViewById(R.id.videoPlayerTitle);
        closeVideoPlayerBtn = findViewById(R.id.closeVideoPlayerBtn);
        exoPlayerView = findViewById(R.id.exoPlayerView);

        snifferContainer = findViewById(R.id.snifferContainer);
        scanNowBtn = findViewById(R.id.scanNowBtn);
        closeSnifferBtn = findViewById(R.id.closeSnifferBtn);
        snifferWebView = findViewById(R.id.snifferWebView);

        detectedSection = findViewById(R.id.detectedSection);
        detectedTitle = findViewById(R.id.detectedTitle);
        clearStreamsBtn = findViewById(R.id.clearStreamsBtn);
        detectedList = findViewById(R.id.detectedList);

        refreshFilesBtn = findViewById(R.id.refreshFilesBtn);
        downloadedList = findViewById(R.id.downloadedList);
    }

    private void initEngineInBackground() {
        engineExecutor.execute(() -> {
            try {
                String ver = YtDlpBridge.INSTANCE.ensureInitialized(this);
                runOnUiThread(() -> engineBadge.setText("Engine Ready (yt-dlp " + ver + " + FFmpeg)"));
            } catch (Exception e) {
                runOnUiThread(() -> engineBadge.setText("Engine init error: " + e.getMessage()));
            }
        });
    }

    private void setupExoPlayer() {
        exoPlayer = new ExoPlayer.Builder(this).build();
        exoPlayerView.setPlayer(exoPlayer);
        exoPlayer.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                runOnUiThread(() -> showStatus("Video preview error: " + error.getMessage(), true));
            }
        });
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void setupSnifferWebView() {
        WebSettings ws = snifferWebView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setAllowFileAccess(false);
        ws.setSupportMultipleWindows(true);
        ws.setJavaScriptCanOpenWindowsAutomatically(false);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        ws.setUserAgentString(MOBILE_UA);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(snifferWebView, true);

        snifferWebView.addJavascriptInterface(new SnifferBridge(), "AndroidSniffer");
        snifferWebView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                return false;
            }
        });

        snifferWebView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String u = request.getUrl().toString();
                if (!u.startsWith("http://") && !u.startsWith("https://")) return true;
                return AD_URL_PATTERN.matcher(u).find() && request.isForMainFrame();
            }

            @Nullable
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                try {
                    String rawUrl = request.getUrl().toString();
                    if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                        String reqUrl = stripByteRangeParams(rawUrl);
                        if (!SEGMENT_ONLY_PATTERN.matcher(reqUrl).find()) {
                            Map<String, String> headers = request.getRequestHeaders();
                            String ref = headers != null ? headers.get("Referer") : null;
                            if (ref == null || ref.isEmpty()) ref = activeSnifferUrl;
                            String ua = (headers != null && headers.get("User-Agent") != null)
                                    ? headers.get("User-Agent") : MOBILE_UA;
                            String cookie = CookieManager.getInstance().getCookie(reqUrl);
                            if ((cookie == null || cookie.isEmpty()) && activeSnifferUrl != null && !activeSnifferUrl.isEmpty()) {
                                cookie = CookieManager.getInstance().getCookie(activeSnifferUrl);
                            }

                            String type = classifyMediaUrl(reqUrl);
                            if (type != null) {
                                addSniffedCandidate(reqUrl, type, ref, cookie, ua, "", -1);
                            } else if (!STATIC_NON_MEDIA_PATTERN.matcher(reqUrl).find()) {
                                String rangeHeader = headers != null ? headers.get("Range") : null;
                                String acceptHeader = headers != null ? headers.get("Accept") : null;
                                boolean isCandidate = (rangeHeader != null && !rangeHeader.isEmpty())
                                        || (acceptHeader != null && (acceptHeader.toLowerCase(Locale.US).contains("video")
                                        || acceptHeader.toLowerCase(Locale.US).contains("mpegurl")))
                                        || looksLikeDynamicMediaUrl(reqUrl);
                                if (!isCandidate && !request.isForMainFrame()
                                        && !AD_URL_PATTERN.matcher(reqUrl).find()
                                        && acceptHeader != null && acceptHeader.contains("*/*")
                                        && !reqUrl.toLowerCase(Locale.US).endsWith(".html")) {
                                    isCandidate = true;
                                }
                                if (isCandidate) {
                                    probeUnknownStreamAsync(reqUrl, ref, cookie, ua);
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (url != null && url.startsWith("http")) activeSnifferUrl = url;
                view.evaluateJavascript(JS_SNIFFER_HOOK, null);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (url != null && url.startsWith("http")) activeSnifferUrl = url;
                view.evaluateJavascript(JS_SNIFFER_HOOK, null);
            }
        });
    }

    private void setupListeners() {
        updateEngineBtn.setOnClickListener(v -> {
            updateEngineBtn.setEnabled(false);
            showStatus("Updating yt-dlp engine...", false);
            engineExecutor.execute(() -> {
                try {
                    String res = YtDlpBridge.INSTANCE.updateEngine(this);
                    runOnUiThread(() -> {
                        updateEngineBtn.setEnabled(true);
                        engineBadge.setText("Engine Ready (" + res + ")");
                        showStatus("Engine update: " + res, false);
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        updateEngineBtn.setEnabled(true);
                        showStatus("Update failed: " + e.getMessage(), true);
                    });
                }
            });
        });

        toggleOptionalBtn.setOnClickListener(v -> {
            if (optionalContainer.getVisibility() == View.VISIBLE) {
                optionalContainer.setVisibility(View.GONE);
                toggleOptionalBtn.setText("+ Optional Settings");
            } else {
                optionalContainer.setVisibility(View.VISIBLE);
                toggleOptionalBtn.setText("- Optional Settings");
            }
        });

        // PREVIEW VIDEO (Clean Video-Only Player — NEVER opens the website!)
        previewBtn.setOnClickListener(v -> {
            String url = normalizeUrl(urlInput.getText().toString());
            if (url.isEmpty()) {
                showStatus("Please enter a URL first.", true);
                return;
            }
            extractVideosAndOptionallyPreview(url, true);
        });

        // FIND / DOWNLOAD
        findBtn.setOnClickListener(v -> {
            String url = normalizeUrl(urlInput.getText().toString());
            if (url.isEmpty()) {
                showStatus("Please enter a URL first.", true);
                return;
            }
            extractVideosAndOptionallyPreview(url, false);
        });

        // OPTIONAL WEB SNIFFER (for ad-protected embed sites where direct extraction fails)
        webSnifferBtn.setOnClickListener(v -> {
            String url = normalizeUrl(urlInput.getText().toString());
            if (url.isEmpty()) {
                showStatus("Please enter a URL first.", true);
                return;
            }
            openWebSniffer(url);
        });

        closeVideoPlayerBtn.setOnClickListener(v -> stopVideoPlayer());

        scanNowBtn.setOnClickListener(v -> {
            if (snifferWebView != null) {
                snifferWebView.evaluateJavascript(JS_SNIFFER_HOOK, null);
                Toast.makeText(this, "Scanning active player...", Toast.LENGTH_SHORT).show();
            }
        });

        closeSnifferBtn.setOnClickListener(v -> closeWebSniffer());

        clearStreamsBtn.setOnClickListener(v -> {
            detectedVideos.clear();
            probedUrls.clear();
            renderDetectedVideos();
        });

        cancelBtn.setOnClickListener(v -> {
            cancelFlag.set(true);
            if (currentProcessId != null && !currentProcessId.isEmpty()) {
                YtDlpBridge.INSTANCE.cancel(currentProcessId);
            }
            showStatus("Cancelling download...", false);
        });

        refreshFilesBtn.setOnClickListener(v -> refreshDownloadedList());
    }

    private void requestLegacyStorageIfNeeded() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                        STORAGE_PERMISSION_CODE
                );
            }
        }
    }

    // --- CORE EXTRACTION (VIDEO-ONLY PREVIEW + LIST) ---

    private void extractVideosAndOptionallyPreview(String url, boolean autoPlayVideoOnly) {
        String customRef = normalizeUrl(refererInput.getText().toString());
        String ck = CookieManager.getInstance().getCookie(url);

        // If user entered a direct MP4/HLS link, immediately show & preview it
        String directType = classifyMediaUrl(url);
        if (directType != null) {
            String ref = customRef.isEmpty() ? getOrigin(url) : customRef;
            VideoCandidate direct = new VideoCandidate(
                    url, "Direct Video", directType, directType, url, "", url, "",
                    ref, ck != null ? ck : "", MOBILE_UA, "", false);
            detectedVideos.clear();
            detectedVideos.put(direct.key, direct);
            renderDetectedVideos();
            fetchCandidateThumbAndMeta(direct);
            if (autoPlayVideoOnly) {
                playRemoteCandidateInExoPlayer(direct);
            } else {
                showStatus("Direct video ready below. Tap Preview or Download.", false);
            }
            return;
        }

        // Extract exact video streams via built-in yt-dlp (YouTube, Shorts, FB, TikTok, IG, Embeds)
        closeWebSniffer();
        detectedVideos.clear();
        probedUrls.clear();
        renderDetectedVideos();

        previewBtn.setEnabled(false);
        findBtn.setEnabled(false);
        showStatus(autoPlayVideoOnly ? "Extracting exact video for preview..." : "Extracting video streams...", false);

        engineExecutor.execute(() -> {
            try {
                String ref = customRef.isEmpty() ? getOrigin(url) : customRef;
                List<YtDlpBridge.ExtractedOption> opts = YtDlpBridge.INSTANCE.extractOptions(
                        this, url, ref, ck != null ? ck : "", MOBILE_UA);

                if (opts != null && !opts.isEmpty()) {
                    List<VideoCandidate> candidates = new ArrayList<>();
                    for (int i = 0; i < opts.size(); i++) {
                        YtDlpBridge.ExtractedOption o = opts.get(i);
                        String key = o.getSourceUrl() + "|" + o.getFormatSelector() + "|" + i;
                        VideoCandidate vc = new VideoCandidate(
                                key,
                                o.getTitle(),
                                o.getLabel(),
                                o.getType(),
                                o.getPreviewVideoUrl(),
                                o.getPreviewAudioUrl(),
                                o.getSourceUrl(),
                                o.getFormatSelector(),
                                customRef.isEmpty() ? o.getReferer() : customRef,
                                o.getCookie(),
                                o.getUserAgent(),
                                o.getThumbnailUrl(),
                                true
                        );
                        vc.durationMs = o.getDurationMs();
                        vc.fileSizeBytes = o.getFileSizeBytes();
                        vc.resolution = o.getResolution();
                        candidates.add(vc);
                    }

                    runOnUiThread(() -> {
                        previewBtn.setEnabled(true);
                        findBtn.setEnabled(true);
                        for (VideoCandidate vc : candidates) {
                            detectedVideos.put(vc.key, vc);
                            fetchCandidateThumbAndMeta(vc);
                        }
                        renderDetectedVideos();
                        showStatus(candidates.size() + " video quality option(s) found.", false);
                        if (autoPlayVideoOnly && !candidates.isEmpty()) {
                            playRemoteCandidateInExoPlayer(candidates.get(0));
                        }
                    });
                } else {
                    runOnUiThread(() -> {
                        previewBtn.setEnabled(true);
                        findBtn.setEnabled(true);
                        showStatus("Direct extract returned no video. Tap 'Ad / Embed Web Sniffer' if this site requires playing past ads.", true);
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> {
                    previewBtn.setEnabled(true);
                    findBtn.setEnabled(true);
                    String msg = e.getMessage() != null ? e.getMessage() : "Extraction failed";
                    if (msg.length() > 180) msg = msg.substring(0, 180) + "...";
                    showStatus("Extract failed: " + msg + " — Try 'Update Engine' (for YouTube) or 'Ad / Embed Web Sniffer' (for embed sites).", true);
                });
            }
        });
    }

    // --- CLEAN VIDEO-ONLY EXOPLAYER PREVIEW (NO WEBSITE!) ---

    @OptIn(markerClass = UnstableApi.class)
    private void playRemoteCandidateInExoPlayer(VideoCandidate vc) {
        if (vc.previewVideoUrl == null || vc.previewVideoUrl.isEmpty()) {
            showStatus("No playable preview stream for this item.", true);
            return;
        }
        try {
            Map<String, String> headers = new HashMap<>();
            headers.put("User-Agent", vc.userAgent != null && !vc.userAgent.isEmpty() ? vc.userAgent : MOBILE_UA);
            if (vc.referer != null && !vc.referer.isEmpty()) {
                headers.put("Referer", vc.referer);
            }
            if (vc.cookie != null && !vc.cookie.isEmpty()) {
                headers.put("Cookie", vc.cookie);
            }

            DefaultHttpDataSource.Factory dsFactory = new DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setDefaultRequestProperties(headers);

            DefaultMediaSourceFactory mediaFactory = new DefaultMediaSourceFactory(this)
                    .setDataSourceFactory(dsFactory);

            MediaSource videoSource = mediaFactory.createMediaSource(MediaItem.fromUri(vc.previewVideoUrl));
            MediaSource finalSource;
            if (vc.previewAudioUrl != null && !vc.previewAudioUrl.isEmpty()) {
                MediaSource audioSource = mediaFactory.createMediaSource(MediaItem.fromUri(vc.previewAudioUrl));
                finalSource = new MergingMediaSource(videoSource, audioSource);
            } else {
                finalSource = videoSource;
            }

            String headerLabel = vc.title.isEmpty() ? "Video Preview" : vc.title;
            if (!vc.label.isEmpty()) headerLabel += " (" + vc.label + ")";
            videoPlayerTitle.setText(headerLabel);
            videoPlayerContainer.setVisibility(View.VISIBLE);

            exoPlayer.stop();
            exoPlayer.setMediaSource(finalSource);
            exoPlayer.prepare();
            exoPlayer.setPlayWhenReady(true);
            videoPlayerContainer.requestFocus();
        } catch (Exception e) {
            showStatus("Preview playback error: " + e.getMessage(), true);
        }
    }

    private void playLocalUriInExoPlayer(Uri uri, String title) {
        videoPlayerTitle.setText(title);
        videoPlayerContainer.setVisibility(View.VISIBLE);
        exoPlayer.stop();
        exoPlayer.setMediaItem(MediaItem.fromUri(uri));
        exoPlayer.prepare();
        exoPlayer.setPlayWhenReady(true);
    }

    private void stopVideoPlayer() {
        if (exoPlayer != null) {
            exoPlayer.stop();
            exoPlayer.clearMediaItems();
        }
        videoPlayerContainer.setVisibility(View.GONE);
    }

    // --- OPTIONAL POST-AD WEB SNIFFER ---

    private void openWebSniffer(String url) {
        activeSnifferUrl = url;
        snifferContainer.setVisibility(View.VISIBLE);
        String customRef = normalizeUrl(refererInput.getText().toString());
        if (!customRef.isEmpty()) {
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Referer", customRef);
            snifferWebView.loadUrl(url, headers);
        } else {
            snifferWebView.loadUrl(url);
        }
        mainHandler.removeCallbacks(periodicScanRunnable);
        mainHandler.postDelayed(periodicScanRunnable, 1400);
        showStatus("Web Sniffer open. Play past ads — detected videos appear below with thumbnails.", false);
    }

    private void closeWebSniffer() {
        mainHandler.removeCallbacks(periodicScanRunnable);
        if (snifferWebView != null) {
            snifferWebView.loadUrl("about:blank");
        }
        snifferContainer.setVisibility(View.GONE);
    }

    private void addSniffedCandidate(
            String url, String type, String referer, String cookie, String ua, String posterUrl, long sizeBytes) {
        VideoCandidate vc = new VideoCandidate(
                url, "", "", type, url, "", url, "", referer, cookie, ua, posterUrl, false);
        vc.fileSizeBytes = sizeBytes;

        boolean added = false;
        synchronized (detectedVideos) {
            if (!detectedVideos.containsKey(vc.key)) {
                detectedVideos.put(vc.key, vc);
                added = true;
            }
        }
        if (added) {
            runOnUiThread(this::renderDetectedVideos);
            fetchCandidateThumbAndMeta(vc);
        }
    }

    private void probeUnknownStreamAsync(String url, String referer, String cookie, String ua) {
        if (!probedUrls.add(url)) return;
        probeExecutor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                conn = openConnection(url, referer, cookie, ua, "bytes=0-2047");
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) return;

                String ct = conn.getContentType();
                String lowerCt = ct != null ? ct.toLowerCase(Locale.US) : "";
                long totalSize = parseTotalSize(conn);

                if (lowerCt.contains("mpegurl") || lowerCt.contains("x-mpegurl")) {
                    addSniffedCandidate(url, "HLS", referer, cookie, ua, "", totalSize);
                    return;
                }
                if (lowerCt.startsWith("video/")) {
                    if (totalSize > 0 && totalSize < 80 * 1024) return;
                    String t = lowerCt.contains("webm") ? "WEBM" : "MP4";
                    addSniffedCandidate(url, t, referer, cookie, ua, "", totalSize);
                    return;
                }

                byte[] head = new byte[1536];
                int read = 0;
                try (InputStream in = conn.getInputStream()) {
                    int n;
                    while (read < head.length && (n = in.read(head, read, head.length - read)) != -1) {
                        read += n;
                    }
                }
                if (read > 10) {
                    String sample = new String(head, 0, read, StandardCharsets.UTF_8).trim();
                    if (sample.startsWith("#EXTM3U")
                            && (sample.contains("#EXTINF") || sample.contains("#EXT-X-STREAM-INF"))) {
                        addSniffedCandidate(url, "HLS", referer, cookie, ua, "", totalSize);
                    } else if (read >= 12 && head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p') {
                        if (totalSize <= 0 || totalSize >= 80 * 1024) {
                            addSniffedCandidate(url, "MP4", referer, cookie, ua, "", totalSize);
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    // --- DOWNLOAD VIA BUILT-IN YT-DLP + FFMPEG (WITH DIRECT FALLBACK) ---

    private void startCandidateDownload(VideoCandidate vc) {
        if (isDownloading) return;
        isDownloading = true;
        cancelFlag.set(false);
        currentProcessId = "dl_" + UUID.randomUUID().toString().substring(0, 8);
        setBusyUi(true);

        String customName = fileNameInput.getText().toString().trim();
        String customRef = normalizeUrl(refererInput.getText().toString());
        String finalRef = customRef.isEmpty() ? vc.referer : customRef;

        downloadExecutor.execute(() -> {
            File workDir = new File(getCacheDir(), "work_" + System.currentTimeMillis());
            workDir.mkdirs();
            try {
                String baseName = buildSafeBaseName(customName, vc.title);
                updateProgress(2, "Starting download...");

                File downloadedFile;
                try {
                    downloadedFile = YtDlpBridge.INSTANCE.downloadVideo(
                            this,
                            vc.downloadSourceUrl,
                            vc.formatSelector,
                            finalRef,
                            vc.cookie,
                            vc.userAgent,
                            workDir,
                            baseName,
                            currentProcessId,
                            (progress, eta, line) -> {
                                int pct = progress >= 0 ? Math.min(99, Math.round(progress)) : 0;
                                String msg = (line != null && !line.trim().isEmpty())
                                        ? line.trim()
                                        : ("Downloading... " + pct + "%");
                                updateProgress(pct, msg);
                            }
                    );
                } catch (Exception ytdlpErr) {
                    if (cancelFlag.get()) throw new Exception("Cancelled");
                    // Fallback direct HTTP download for plain MP4/WebM streams
                    if (!"HLS".equalsIgnoreCase(vc.type) && vc.previewVideoUrl.startsWith("http")) {
                        downloadedFile = downloadDirectHttp(vc.previewVideoUrl, finalRef, vc.cookie, vc.userAgent, workDir, baseName);
                    } else {
                        throw ytdlpErr;
                    }
                }

                if (cancelFlag.get()) {
                    throw new Exception("Cancelled");
                }

                String fileName = downloadedFile.getName();
                String mime = fileName.toLowerCase(Locale.US).endsWith(".webm") ? "video/webm" : "video/mp4";
                long size = downloadedFile.length();
                saveTempToDownloads(downloadedFile, fileName, mime);

                runOnUiThread(() -> {
                    isDownloading = false;
                    currentProcessId = "";
                    setBusyUi(false);
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(100);
                    showStatus("Saved: " + fileName + " (" + formatBytes(size) + ") in Download/" + SUBFOLDER, false);
                    refreshDownloadedList();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isDownloading = false;
                    currentProcessId = "";
                    setBusyUi(false);
                    showStatus(cancelFlag.get() ? "Download cancelled." : ("Download failed: " + e.getMessage()), true);
                });
            } finally {
                deleteRecursive(workDir);
            }
        });
    }

    private File downloadDirectHttp(
            String url, String referer, String cookie, String ua, File workDir, String baseName) throws Exception {
        updateProgress(5, "Direct download starting...");
        HttpURLConnection conn = openConnection(url, referer, cookie, ua, null);
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
            long total = conn.getContentLengthLong();
            String ext = url.toLowerCase(Locale.US).contains(".webm") ? ".webm" : ".mp4";
            File outFile = new File(workDir, baseName + ext);
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 OutputStream out = new FileOutputStream(outFile)) {
                byte[] buf = new byte[64 * 1024];
                long received = 0;
                int n;
                long lastUi = 0;
                while ((n = in.read(buf)) != -1) {
                    if (cancelFlag.get()) throw new Exception("Cancelled");
                    out.write(buf, 0, n);
                    received += n;
                    long now = System.currentTimeMillis();
                    if (now - lastUi > 250) {
                        lastUi = now;
                        if (total > 0) {
                            int pct = (int) Math.min(99, (received * 100L) / total);
                            updateProgress(pct, "Downloading... " + pct + "% (" + formatBytes(received) + " / " + formatBytes(total) + ")");
                        } else {
                            updateProgress(50, "Downloading... " + formatBytes(received));
                        }
                    }
                }
            }
            return outFile;
        } finally {
            conn.disconnect();
        }
    }

    // --- THUMBNAIL & METADATA LOADER ---

    private void fetchCandidateThumbAndMeta(VideoCandidate vc) {
        probeExecutor.execute(() -> {
            // 1. Load thumbnail URL if available (YouTube/FB/TikTok/IG/poster)
            if (vc.thumbnailUrl != null && vc.thumbnailUrl.startsWith("http")) {
                Bitmap img = downloadImageBitmap(vc.thumbnailUrl, vc.referer, vc.userAgent);
                if (img != null) {
                    Bitmap scaled = scaleThumbnail(img);
                    if (scaled != img) img.recycle();
                    thumbCache.put(vc.key, scaled);
                    runOnUiThread(this::renderDetectedVideos);
                    if (vc.fromEngine) return;
                }
            }

            // 2. For sniffed embed streams, extract actual video frame & duration to distinguish ads vs real video
            if (!vc.fromEngine && vc.previewVideoUrl.startsWith("http")) {
                Bitmap frame = extractRemoteFrameAndMeta(vc);
                if (vc.durationMs > 0 && vc.durationMs <= 26_000L) {
                    vc.likelyAd = true;
                }
                vc.metadataLoaded = true;
                if (frame != null) {
                    Bitmap scaled = scaleThumbnail(frame);
                    if (scaled != frame) frame.recycle();
                    thumbCache.put(vc.key, scaled);
                }
                runOnUiThread(this::renderDetectedVideos);
            }
        });
    }

    @Nullable
    private Bitmap downloadImageBitmap(String imgUrl, String referer, String ua) {
        HttpURLConnection conn = null;
        try {
            conn = openConnection(imgUrl, referer, "", ua, null);
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return null;
            try (InputStream in = new BufferedInputStream(conn.getInputStream())) {
                return BitmapFactory.decodeStream(in);
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    @Nullable
    private Bitmap extractRemoteFrameAndMeta(VideoCandidate vc) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            Map<String, String> headers = new HashMap<>();
            headers.put("User-Agent", vc.userAgent != null ? vc.userAgent : MOBILE_UA);
            if (!vc.referer.isEmpty()) headers.put("Referer", vc.referer);
            if (!vc.cookie.isEmpty()) headers.put("Cookie", vc.cookie);
            retriever.setDataSource(vc.previewVideoUrl, headers);

            String durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (durStr != null) {
                try {
                    vc.durationMs = Long.parseLong(durStr);
                } catch (Exception ignored) {
                }
            }
            String w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            if (w != null && h != null) vc.resolution = w + "x" + h;

            long timeUs = vc.durationMs > 4000 ? 2_000_000L : 500_000L;
            Bitmap frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            return frame;
        } catch (Exception e) {
            return null;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    private void loadLocalThumbAsync(DownloadedItem item, ImageView targetView, TextView metaView) {
        String key = "local:" + item.uri.toString();
        Bitmap cached = thumbCache.get(key);
        if (cached != null) {
            targetView.setImageBitmap(cached);
            if (item.durationMs > 0) {
                metaView.setText(formatDuration(item.durationMs) + " • " + formatBytes(item.size));
            }
            return;
        }
        probeExecutor.execute(() -> {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            Bitmap scaled = null;
            try {
                retriever.setDataSource(this, item.uri);
                String durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (durStr != null) {
                    try {
                        item.durationMs = Long.parseLong(durStr);
                    } catch (Exception ignored) {
                    }
                }
                Bitmap raw = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (raw == null) raw = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (raw != null) {
                    scaled = scaleThumbnail(raw);
                    if (scaled != raw) raw.recycle();
                    thumbCache.put(key, scaled);
                }
            } catch (Exception ignored) {
            } finally {
                try {
                    retriever.release();
                } catch (Exception ignored) {
                }
            }

            final Bitmap finalBmp = scaled;
            runOnUiThread(() -> {
                if (finalBmp != null && key.equals(targetView.getTag())) {
                    targetView.setImageBitmap(finalBmp);
                }
                if (item.durationMs > 0 && key.equals(targetView.getTag())) {
                    metaView.setText(formatDuration(item.durationMs) + " • " + formatBytes(item.size));
                }
            });
        });
    }

    // --- UI RENDERERS ---

    private void renderDetectedVideos() {
        detectedList.removeAllViews();
        List<VideoCandidate> snapshot;
        synchronized (detectedVideos) {
            snapshot = new ArrayList<>(detectedVideos.values());
        }
        if (snapshot.isEmpty()) {
            detectedSection.setVisibility(View.GONE);
            return;
        }

        // For web-sniffed items, show newest at top (so post-ad video appears first)
        if (!snapshot.get(0).fromEngine) {
            Collections.reverse(snapshot);
        }

        detectedSection.setVisibility(View.VISIBLE);
        detectedTitle.setText("Detected Videos (" + snapshot.size() + ")");

        for (VideoCandidate vc : snapshot) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_item);
            int pad = dp(10);
            card.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            card.setLayoutParams(lp);

            // Row: Small Thumbnail on Left + Video Info on Right
            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);

            ImageView thumb = createThumbImageView();
            Bitmap cachedBmp = thumbCache.get(vc.key);
            if (cachedBmp != null) {
                thumb.setImageBitmap(cachedBmp);
            }
            topRow.addView(thumb);

            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            ilp.leftMargin = dp(10);
            infoCol.setLayoutParams(ilp);

            StringBuilder badgeLine = new StringBuilder();
            if (!vc.label.isEmpty()) badgeLine.append(vc.label).append(" • ");
            badgeLine.append(vc.type);
            if (vc.likelyAd) badgeLine.append(" • AD?");
            if (vc.durationMs > 0) badgeLine.append(" • ").append(formatDuration(vc.durationMs));
            else if (!vc.metadataLoaded) badgeLine.append(" • Loading...");
            if (!vc.resolution.isEmpty()) badgeLine.append(" • ").append(vc.resolution);
            if (vc.fileSizeBytes > 0) badgeLine.append(" • ").append(formatBytes(vc.fileSizeBytes));

            TextView badge = new TextView(this);
            badge.setText(badgeLine.toString());
            badge.setTextColor(Color.parseColor(vc.likelyAd ? "#F59E0B" : "#38BDF8"));
            badge.setTextSize(12f);
            infoCol.addView(badge);

            TextView subTv = new TextView(this);
            subTv.setText(!vc.title.isEmpty() ? vc.title : vc.previewVideoUrl);
            subTv.setTextColor(Color.parseColor("#CBD5E1"));
            subTv.setTextSize(11.5f);
            subTv.setMaxLines(2);
            infoCol.addView(subTv);

            topRow.addView(infoCol);
            card.addView(topRow);

            // Buttons: Preview (Video-Only) | Download | Copy
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            alp.topMargin = dp(8);
            actions.setLayoutParams(alp);

            Button pvBtn = makeSmallButton("Preview", "#7C3AED");
            pvBtn.setOnClickListener(v -> playRemoteCandidateInExoPlayer(vc));

            Button dlBtn = makeSmallButton("Download", vc.likelyAd ? "#475569" : "#16A34A");
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
            dlp.leftMargin = dp(8);
            dlBtn.setLayoutParams(dlp);
            dlBtn.setOnClickListener(v -> startCandidateDownload(vc));

            Button cpBtn = makeSmallButton("Copy", "#334155");
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
            clp.leftMargin = dp(8);
            cpBtn.setLayoutParams(clp);
            cpBtn.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("video_url", vc.previewVideoUrl));
                    Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
                }
            });

            actions.addView(pvBtn);
            actions.addView(dlBtn);
            actions.addView(cpBtn);
            card.addView(actions);
            detectedList.addView(card);
        }
    }

    private void refreshDownloadedList() {
        probeExecutor.execute(() -> {
            List<DownloadedItem> items = new ArrayList<>();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = getContentResolver();
                String[] projection = {
                        MediaStore.Downloads._ID,
                        MediaStore.Downloads.DISPLAY_NAME,
                        MediaStore.Downloads.SIZE,
                        MediaStore.Downloads.RELATIVE_PATH
                };
                String selection = MediaStore.Downloads.RELATIVE_PATH + " LIKE ?";
                String[] args = {"%" + SUBFOLDER + "%"};
                String sort = MediaStore.Downloads.DATE_ADDED + " DESC";
                try (Cursor c = resolver.query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, args, sort)) {
                    if (c != null) {
                        int idCol = c.getColumnIndexOrThrow(MediaStore.Downloads._ID);
                        int nameCol = c.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME);
                        int sizeCol = c.getColumnIndexOrThrow(MediaStore.Downloads.SIZE);
                        while (c.moveToNext()) {
                            long id = c.getLong(idCol);
                            String name = c.getString(nameCol);
                            long size = c.getLong(sizeCol);
                            Uri uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id);
                            items.add(new DownloadedItem(name, size, uri, null));
                        }
                    }
                } catch (Exception ignored) {
                }
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), SUBFOLDER);
                File[] list = dir.listFiles();
                if (list != null) {
                    for (File f : list) {
                        if (f.isFile()) {
                            items.add(new DownloadedItem(f.getName(), f.length(), Uri.fromFile(f), f));
                        }
                    }
                }
            }
            runOnUiThread(() -> renderDownloadedList(items));
        });
    }

    private void renderDownloadedList(List<DownloadedItem> items) {
        downloadedList.removeAllViews();
        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No downloaded videos yet.");
            empty.setTextColor(Color.parseColor("#94A3B8"));
            empty.setTextSize(13f);
            downloadedList.addView(empty);
            return;
        }

        for (DownloadedItem item : items) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_item);
            int pad = dp(10);
            card.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            card.setLayoutParams(lp);

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);

            ImageView thumb = createThumbImageView();
            thumb.setTag("local:" + item.uri.toString());
            topRow.addView(thumb);

            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            ilp.leftMargin = dp(10);
            infoCol.setLayoutParams(ilp);

            TextView title = new TextView(this);
            title.setText(item.name);
            title.setTextColor(Color.parseColor("#F1F5F9"));
            title.setTextSize(13f);
            title.setMaxLines(2);
            infoCol.addView(title);

            TextView meta = new TextView(this);
            meta.setText(formatBytes(item.size));
            meta.setTextColor(Color.parseColor("#94A3B8"));
            meta.setTextSize(12f);
            infoCol.addView(meta);

            topRow.addView(infoCol);
            card.addView(topRow);
            loadLocalThumbAsync(item, thumb, meta);

            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.topMargin = dp(8);
            btns.setLayoutParams(blp);

            Button playBtn = makeSmallButton("Play", "#7C3AED");
            playBtn.setOnClickListener(v -> playLocalUriInExoPlayer(item.uri, item.name));

            Button delBtn = makeSmallButton("Delete", "#DC2626");
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
            dlp.leftMargin = dp(8);
            delBtn.setLayoutParams(dlp);
            delBtn.setOnClickListener(v -> {
                try {
                    if (item.legacyFile != null) item.legacyFile.delete();
                    else getContentResolver().delete(item.uri, null, null);
                    refreshDownloadedList();
                } catch (Exception e) {
                    Toast.makeText(this, "Delete failed", Toast.LENGTH_SHORT).show();
                }
            });

            btns.addView(playBtn);
            btns.addView(delBtn);
            card.addView(btns);
            downloadedList.addView(card);
        }
    }

    // --- STORAGE & HELPERS ---

    private void saveTempToDownloads(File tempFile, String fileName, String mimeType) throws Exception {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + SUBFOLDER);
            values.put(MediaStore.Downloads.IS_PENDING, 1);

            ContentResolver resolver = getContentResolver();
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new Exception("Cannot create file in Downloads");

            try (InputStream in = new FileInputStream(tempFile);
                 OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new Exception("Cannot open output stream");
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
            values.clear();
            values.put(MediaStore.Downloads.IS_PENDING, 0);
            resolver.update(uri, values, null, null);
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), SUBFOLDER);
            if (!dir.exists() && !dir.mkdirs()) dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            File dest = new File(dir, fileName);
            try (InputStream in = new FileInputStream(tempFile);
                 OutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
        }
    }

    private HttpURLConnection openConnection(
            String targetUrl, String referer, String cookie, String ua, @Nullable String rangeHeader) throws Exception {
        String current = targetUrl;
        for (int hops = 0; hops < 6; hops++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(25000);
            conn.setRequestProperty("User-Agent", ua != null && !ua.isEmpty() ? ua : MOBILE_UA);
            conn.setRequestProperty("Accept", "*/*");
            if (rangeHeader != null && !rangeHeader.isEmpty()) conn.setRequestProperty("Range", rangeHeader);
            if (referer != null && !referer.isEmpty()) conn.setRequestProperty("Referer", referer);
            if (cookie != null && !cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);

            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null) break;
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            return conn;
        }
        throw new Exception("Too many redirects");
    }

    private long parseTotalSize(HttpURLConnection conn) {
        String cr = conn.getHeaderField("Content-Range");
        if (cr != null) {
            int slash = cr.lastIndexOf('/');
            if (slash != -1) {
                try {
                    return Long.parseLong(cr.substring(slash + 1).trim());
                } catch (Exception ignored) {
                }
            }
        }
        return conn.getContentLengthLong();
    }

    private String stripByteRangeParams(String url) {
        if (url == null) return "";
        String lower = url.toLowerCase(Locale.US);
        if (lower.contains("fbcdn.net") || lower.contains("cdninstagram.com")) {
            return url.replaceAll("([?&])bytestart=\\d+&?", "$1")
                    .replaceAll("([?&])byteend=\\d+&?", "$1")
                    .replaceAll("[?&]+$", "")
                    .replace("?&", "?");
        }
        return url;
    }

    private boolean looksLikeDynamicMediaUrl(String rawUrl) {
        String lower = rawUrl.toLowerCase(Locale.US);
        return lower.contains("get_file")
                || lower.contains("videoplayback")
                || lower.contains("mime=video")
                || lower.contains("fbcdn.net")
                || lower.contains("cdninstagram.com")
                || lower.contains("tiktokcdn")
                || lower.contains("/hls/")
                || lower.contains("/playlist")
                || lower.contains("/chunklist")
                || lower.contains("/master")
                || lower.contains("/manifest")
                || lower.contains("/stream/")
                || lower.contains("/video/");
    }

    @Nullable
    private String classifyMediaUrl(String rawUrl) {
        if (rawUrl == null) return null;
        String lower = rawUrl.toLowerCase(Locale.US);
        if (SEGMENT_ONLY_PATTERN.matcher(lower).find() || STATIC_NON_MEDIA_PATTERN.matcher(lower).find()) {
            return null;
        }
        if (lower.contains(".m3u8")) return "HLS";
        if (lower.contains(".mp4") || lower.contains(".m4v")) return "MP4";
        if (lower.contains(".webm")) return "WEBM";
        if (lower.contains(".mkv") || lower.contains(".mov")) return "VIDEO";
        return null;
    }

    private ImageView createThumbImageView() {
        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(96), dp(60)));
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundResource(R.drawable.bg_thumb);
        iv.setImageResource(R.drawable.ic_video_placeholder);
        return iv;
    }

    private Bitmap scaleThumbnail(Bitmap src) {
        int maxW = 240;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxW || w <= 0 || h <= 0) return src;
        return Bitmap.createScaledBitmap(src, maxW, Math.max(1, (h * maxW) / w), true);
    }

    private Button makeSmallButton(String text, String hexColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(12f);
        b.setBackgroundColor(Color.parseColor(hexColor));
        b.setPadding(dp(11), 0, dp(11), 0);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34)));
        return b;
    }

    private void setBusyUi(boolean busy) {
        findBtn.setEnabled(!busy);
        previewBtn.setEnabled(!busy);
        cancelBtn.setVisibility(busy ? View.VISIBLE : View.GONE);
        progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (busy) progressBar.setProgress(0);
    }

    private void updateProgress(int pct, String msg) {
        runOnUiThread(() -> {
            progressBar.setVisibility(View.VISIBLE);
            progressBar.setProgress(pct);
            showStatus(msg, false);
        });
    }

    private void showStatus(String msg, boolean isError) {
        statusText.setVisibility(View.VISIBLE);
        statusText.setText(msg);
        statusText.setTextColor(Color.parseColor(isError ? "#FCA5A5" : "#86EFAC"));
    }

    private String normalizeUrl(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        if (s.toLowerCase(Locale.US).startsWith("http://") || s.toLowerCase(Locale.US).startsWith("https://")) {
            int idx = s.indexOf("://");
            return s.substring(0, idx).toLowerCase(Locale.US) + s.substring(idx);
        }
        if (s.startsWith("//")) return "https:" + s;
        return "https://" + s;
    }

    private String getOrigin(String url) {
        try {
            URL u = new URL(url);
            return u.getProtocol() + "://" + u.getAuthority() + "/";
        } catch (Exception e) {
            return "";
        }
    }

    private String buildSafeBaseName(String custom, String title) {
        String raw = (custom != null && !custom.isEmpty()) ? custom : title;
        if (raw == null || raw.trim().isEmpty()) {
            return "video_" + System.currentTimeMillis();
        }
        String clean = raw.replaceAll("[^\\w\\- ]+", "_").trim().replaceAll("\\s+", "_");
        if (clean.length() > 70) clean = clean.substring(0, 70);
        return clean.isEmpty() ? ("video_" + System.currentTimeMillis()) : clean;
    }

    private void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) deleteRecursive(k);
            }
        }
        f.delete();
    }

    private String formatDuration(long ms) {
        long totalSec = Math.max(0, ms / 1000L);
        long hrs = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hrs > 0) return String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs);
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }

    private String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        String[] units = {"B", "KB", "MB", "GB"};
        double v = bytes;
        int i = 0;
        while (v >= 1024.0 && i < units.length - 1) {
            v /= 1024.0;
            i++;
        }
        return String.format(Locale.US, "%.2f %s", v, units[i]);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (exoPlayer != null) {
            exoPlayer.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacks(periodicScanRunnable);
        cancelFlag.set(true);
        if (currentProcessId != null && !currentProcessId.isEmpty()) {
            YtDlpBridge.INSTANCE.cancel(currentProcessId);
        }
        if (exoPlayer != null) {
            exoPlayer.release();
            exoPlayer = null;
        }
        engineExecutor.shutdownNow();
        downloadExecutor.shutdownNow();
        probeExecutor.shutdownNow();
        if (snifferWebView != null) {
            snifferWebView.destroy();
        }
    }
}
