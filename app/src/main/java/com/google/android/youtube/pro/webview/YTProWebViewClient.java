package com.google.android.youtube.pro.webview;

import android.content.Intent;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceError;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.google.android.youtube.pro.ForegroundService;
import com.google.android.youtube.pro.MainActivity;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import android.util.Log;

public class YTProWebViewClient extends WebViewClient {
	
	private final MainActivity activity;
	private final YTProWebView web;
	private int scriptRetries;
	private String currentPageUrl;
	
	public YTProWebViewClient(MainActivity activity, YTProWebView web) {
		this.activity = activity;
		this.web = web;
	}
	
	@Override
	public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
		String url = request.getUrl().toString();

		if (url.contains("accounts.google.com") ||
    url.contains("myaccount.google.com") ||
    url.contains("accounts.youtube.com") || 
    url.contains("google.com/signin") ||
    url.contains("google.com/oauth") ||
    url.contains("googleapis.com/oauth") ||
    url.contains("/signin") ||              
    url.contains("SetSID")) {             
        return super.shouldInterceptRequest(view, request);
}

		
		if (request.isForMainFrame() && (url.contains("m.youtube.com") || url.contains("www.youtube.com"))) {
			try {
				URL newUrl = new URL(url);
				HttpsURLConnection connection = (HttpsURLConnection) newUrl.openConnection();
				connection.setRequestMethod(request.getMethod());
				connection.setConnectTimeout(10000);
				connection.setReadTimeout(15000);
				
				for (Map.Entry<String, String> header : request.getRequestHeaders().entrySet()) {
					if (!header.getKey().equalsIgnoreCase("Accept-Encoding")) {
						connection.setRequestProperty(header.getKey(), header.getValue());
					}
				}
				
				String cookies = android.webkit.CookieManager.getInstance().getCookie(url);
				if (cookies != null) connection.setRequestProperty("Cookie", cookies);
				
				connection.connect();
				
				Map<String, String> safeHeaders = new HashMap<>();
				for (Map.Entry<String, List<String>> entry : connection.getHeaderFields().entrySet()) {
					if (entry.getKey() != null) {
						String headerName = entry.getKey().toLowerCase();
						if (!headerName.equals("content-security-policy") && !headerName.equals("content-security-policy-report-only")) {
							safeHeaders.put(entry.getKey(), String.join(", ", entry.getValue()));
						}
					}
				}
				
				InputStream is = connection.getInputStream();
				BufferedReader reader = new BufferedReader(new InputStreamReader(is));
				StringBuilder html = new StringBuilder();
				String line;
				while ((line = reader.readLine()) != null) {
					if (line.toLowerCase().contains("content-security-policy")) {
						line = line.replaceAll("<meta.*?http-equiv=[\"']?Content-Security-Policy[\"']?.*?>", "");
					}
					html.append(line).append("\n");
				}
				
				InputStream modifiedHtmlStream = new ByteArrayInputStream(html.toString().getBytes("UTF-8"));
				return new WebResourceResponse("text/html", "utf-8", connection.getResponseCode(), "OK", safeHeaders, modifiedHtmlStream);
				
			} catch (java.net.UnknownHostException | java.net.ConnectException
					| java.net.SocketTimeoutException | java.net.NoRouteToHostException e) {
				if ("GET".equals(request.getMethod())) {
					activity.failedUrl = url;
					activity.offline = true;
					return new WebResourceResponse("text/html", "utf-8", 200, "OK",
							java.util.Collections.singletonMap("Cache-Control", "no-store"),
							new ByteArrayInputStream(offlineHtml(view.getContext(), url).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
				}
				return super.shouldInterceptRequest(view, request);
			} catch (Exception e) {
				return super.shouldInterceptRequest(view, request);
			}
		}
		
		
		if (url.startsWith("https://www.google.com/js/") || 
		url.startsWith("https://www.google.com/recaptcha/") ||
		url.startsWith("https://www.google.com/js/th/")) {
			
			try {
				HttpsURLConnection conn = (HttpsURLConnection) new URL(url).openConnection();
				conn.setRequestProperty("User-Agent", request.getRequestHeaders().get("User-Agent"));
				conn.setRequestProperty("Referer", "https://www.youtube.com/");
				conn.setInstanceFollowRedirects(true);
				conn.setConnectTimeout(10000);
				conn.setReadTimeout(10000);
				conn.connect();
				
				String mimeType = conn.getContentType();
				String encoding = conn.getContentEncoding();
				if (encoding == null) encoding = "utf-8";
				if (mimeType == null) mimeType = "application/javascript";
				
				Map<String, String> headers = new HashMap<>();
				headers.put("Access-Control-Allow-Origin", "*");
				headers.put("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
				headers.put("Access-Control-Allow-Headers", "*");
				headers.put("Cross-Origin-Resource-Policy", "cross-origin");
				
				return new WebResourceResponse(
				mimeType, encoding,
				conn.getResponseCode(), "OK",
				headers, conn.getInputStream()
				);
				
			} catch (Exception e) {
				Log.e("YTPRO_WVC", "Google JS fetch failed: " + e.getMessage());
			}
		}
		
		
		if (url.contains("youtube.com/ytpro_cdn/")) {
			String modifiedUrl = url;
			if (url.contains("youtube.com/ytpro_cdn/esm")) modifiedUrl = url.replace("youtube.com/ytpro_cdn/esm", "esm.sh");
			else if (url.contains("youtube.com/ytpro_cdn/npm")) modifiedUrl = url.replace("youtube.com/ytpro_cdn", "cdn.jsdelivr.net");
			
			try {
				URL newUrl = new URL(modifiedUrl);
				HttpsURLConnection connection = (HttpsURLConnection) newUrl.openConnection();
                
				connection.setUseCaches(false);
                connection.setDefaultUseCaches(false);
                connection.addRequestProperty("Cache-Control", "no-cache, no-store, must-revalidate");
                connection.addRequestProperty("Pragma", "no-cache");
                connection.addRequestProperty("Expires", "0");
                connection.setRequestProperty("User-Agent", "YTPRO");
                connection.setRequestProperty("Accept", "**");
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                
                connection.setRequestMethod("GET");
				connection.connect();
				
				String mimeType = connection.getContentType() != null ? connection.getContentType() : "application/javascript";
				String encoding = connection.getContentEncoding() != null ? connection.getContentEncoding() : "utf-8";
				
				if (encoding == null) encoding = "utf-8";
                String contentType = connection.getContentType();
                if (contentType == null) {
                    contentType = "application/javascript";
                }

                Map<String, String> headers = new HashMap<>();
                headers.put("Access-Control-Allow-Origin", "*");
                headers.put("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
                headers.put("Access-Control-Allow-Headers", "*");
                headers.put("Content-Type", contentType);
                headers.put("Access-Control-Allow-Credentials", "true");
                headers.put("Cross-Origin-Resource-Policy", "cross-origin");
                
                
				if (request.getMethod().equals("OPTIONS")) {
					return new WebResourceResponse("text/plain", "UTF-8", 204, "No Content", headers, null);
				}
				
				return new WebResourceResponse(mimeType, encoding, connection.getResponseCode(), "OK", headers, connection.getInputStream());
			} catch (Exception e) {
				return super.shouldInterceptRequest(view, request);
			}
		}
		
		return super.shouldInterceptRequest(view, request);
	}
	
	@Override
	public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
		if (request.isForMainFrame()) {
			activity.failedUrl = request.getUrl().toString();
			activity.offline = true;
			view.stopLoading();
			view.loadDataWithBaseURL(activity.failedUrl, YTProWebViewClient.offlineHtml(view.getContext(), activity.failedUrl),
					"text/html", "utf-8", activity.failedUrl);
		}
		super.onReceivedError(view, request, error);
	}

	private static String fallbackOfflineHtml(String url) {
		String safeUrl = org.json.JSONObject.quote(url).replace("</", "<\\/");
		return "<!doctype html><html><head><meta charset=utf-8>"
				+ "<meta name=viewport content='width=device-width,initial-scale=1'><title>Offline</title>"
				+ "<style>html,body{margin:0;height:100%;background:#0f0f0f;color:#fff;font:16px sans-serif}"
				+ "body{display:flex;flex-direction:column;align-items:center;justify-content:center;gap:16px;text-align:center}"
				+ ".sp{width:36px;height:36px;border:4px solid #444;border-top-color:#f33;border-radius:50%;animation:r 1s linear infinite}"
				+ "@keyframes r{to{transform:rotate(360deg)}}"
				+ "button{background:#272727;color:#fff;border:0;border-radius:18px;padding:10px 20px;font:inherit}</style></head><body>"
				+ "<div class=sp></div><div>No connection. Reconnecting...</div><button id=b>Retry now</button>"
				+ "<script>var u=" + safeUrl + ",t=2000,k;"
				+ "function p(){clearTimeout(k);fetch(u,{method:'HEAD',cache:'no-store'})"
				+ ".then(function(){location.replace(u)})"
				+ ".catch(function(){k=setTimeout(p,t);t=Math.min(t*2,15000)})}"
				+ "document.getElementById('b').onclick=function(){t=2000;p()};"
				+ "addEventListener('online',function(){t=2000;p()});p();</script></body></html>";
	}

	static String offlineHtml(android.content.Context ctx, String url) {
		try {
			int night = ctx.getResources().getConfiguration().uiMode
					& android.content.res.Configuration.UI_MODE_NIGHT_MASK;
			String theme = (night == android.content.res.Configuration.UI_MODE_NIGHT_NO) ? "light" : "dark";
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			try (java.io.InputStream in = ctx.getAssets().open("offline.html")) {
				byte[] buf = new byte[4096];
				int n;
				while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
			}
			String html = out.toString("UTF-8");
			String safeUrl = org.json.JSONObject.quote(url).replace("</", "<\\/");
			// theme first, URL last, so text inside the URL can never be replaced
			return html.replace("__THEME__", theme).replace("__URL__", safeUrl);
		} catch (Exception e) {
			return fallbackOfflineHtml(url);
		}
	}

	@Override
	public void onPageFinished(WebView view, String url) {
		if (!url.equals(currentPageUrl)) {
			currentPageUrl = url;
			scriptRetries = 0;
		}
		if (!activity.offline) {
			injectScripts();
			web.evaluateJavascript("(function(){if(window.__ytproUnmute2)return;window.__ytproUnmute2=1;"
					+ "function P(){return document.querySelector('.html5-video-player')||document.getElementById('movie_player');}"
					+ "function B(){var p=P();if(!p)return null;"
					+ "var b=p.querySelector('.ytp-unmute,[class*=\"unmute\"]');"
					+ "if(b&&b.getClientRects().length>0)return b;"
					+ "var a=p.querySelectorAll('button,div,span');"
					+ "for(var i=0;i<a.length;i++){var e=a[i];"
					+ "if(e.children.length===0&&/unmute/i.test(e.textContent||'')&&e.getClientRects().length>0)return e;}"
					+ "return null;}"
					+ "function U(v){try{var p=P();if(p&&typeof p.unMute==='function')p.unMute();"
					+ "var b=B();if(b)b.click();if(v&&v.muted)v.muted=false;}catch(e){}}"
					+ "function T(v){var n=0;(function t(){U(v);setTimeout(function(){"
					+ "if((v.muted||B())&&++n<10)t();},400);})();}"
					+ "document.addEventListener('loadstart',function(e){"
					+ "if(e.target&&e.target.tagName==='VIDEO')e.target.__yu=0;},true);"
					+ "document.addEventListener('playing',function(e){var v=e.target;"
					+ "if(v&&v.tagName==='VIDEO'&&!v.__yu){v.__yu=1;T(v);}},true);"
					+ "document.querySelectorAll('video').forEach(function(v){"
					+ "if(!v.paused&&!v.__yu){v.__yu=1;T(v);}});})()", null);
			checkScriptLoaded(url);
		}
		
		
		
		
		if (!activity.offline && !url.contains("youtube.com/watch") && !url.contains("youtube.com/shorts") && activity.isPlaying) {
			activity.isPlaying = false;
			activity.mediaSession = false;
			activity.stopService(new Intent(activity.getApplicationContext(), ForegroundService.class));
		}
		super.onPageFinished(view, url);
	}

	private void injectScripts() {
		web.evaluateJavascript("if (window.trustedTypes && window.trustedTypes.createPolicy && !window.trustedTypes.defaultPolicy) {window.trustedTypes.createPolicy('default', {createHTML: (string) => string,createScriptURL: string => string, createScript: string => string, });}", null);
		web.evaluateJavascript("(function () { var script = document.createElement('script'); script.src='https://youtube.com/ytpro_cdn/npm/ytpro@latest'; document.body.appendChild(script);  })();", null);
		web.evaluateJavascript("(function () { var script = document.createElement('script'); script.src='https://youtube.com/ytpro_cdn/npm/ytpro@latest/bgplay.js'; document.body.appendChild(script);  })();", null);
		web.evaluateJavascript("(function () { var script = document.createElement('script');script.type='module';script.src='https://youtube.com/ytpro_cdn/npm/ytpro@latest/innertube.js'; document.body.appendChild(script);  })();", null);
	}

	private void checkScriptLoaded(String url) {
		web.evaluateJavascript("typeof YTProVer", result -> {
			if ("\"undefined\"".equals(result) && scriptRetries < 3 && url.equals(web.getUrl())) {
				scriptRetries++;
				web.postDelayed(() -> {
					if (!activity.offline && url.equals(web.getUrl())) {
						injectScripts();
						checkScriptLoaded(url);
					}
				}, 3000);
			} else if (!"\"undefined\"".equals(result)) {
				scriptRetries = 0;
			}
		});
	}
}
