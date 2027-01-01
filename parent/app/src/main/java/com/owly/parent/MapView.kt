package com.owly.parent

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Real map — WebView + Leaflet + CartoDB dark tiles (no API key needed).
 * invalidateSize is called after load so the map does not stay blank.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MapView(lat: Double, lng: Double, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                webViewClient = WebViewClient()
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // Transparent so the stylised map backdrop shows through when the
                // online tiles fail to load (offline / blocked network).
                setBackgroundColor(0x00000000)
                loadDataWithBaseURL("https://www.openstreetmap.org/", buildHtml(lat, lng), "text/html", "utf-8", null)
                // Remember the rendered coordinates so update doesn't reload every recomposition.
                tag = "$lat,$lng"
            }
        },
        update = { web ->
            // Reload only when the child's coordinates actually change so the marker
            // follows without flickering / re-fetching tiles on every recomposition.
            val key = "$lat,$lng"
            if (web.tag != key) {
                web.tag = key
                web.loadDataWithBaseURL("https://www.openstreetmap.org/", buildHtml(lat, lng), "text/html", "utf-8", null)
            }
        },
        onRelease = { web ->
            // Destroy the WebView when the loc tab leaves composition to avoid leaking
            // the WebView (and its Activity context).
            web.loadUrl("about:blank")
            web.removeAllViews()
            web.destroy()
        }
    )
}

private fun buildHtml(lat: Double, lng: Double): String = """
<!DOCTYPE html><html><head>
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
<style>html,body{height:100%;margin:0;background:transparent}#m{position:absolute;inset:0;background:transparent}</style>
</head><body><div id="m"></div>
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<script>
  function init(){
    if(!window.L){ setTimeout(init,200); return; }
    var map = L.map('m', {zoomControl:false, attributionControl:false}).setView([$lat,$lng], 15);
    L.tileLayer('https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png', {maxZoom:19, subdomains:'abcd'}).addTo(map);
    var icon = L.divIcon({className:'', html:'<div style="width:22px;height:22px;border-radius:50% 50% 50% 0;transform:rotate(-45deg);background:#fbbf24;box-shadow:0 4px 10px rgba(0,0,0,.5)"></div>', iconSize:[22,22], iconAnchor:[11,22]});
    L.marker([$lat,$lng], {icon:icon}).addTo(map);
    setTimeout(function(){ map.invalidateSize(); map.setView([$lat,$lng], 15); }, 350);
    setTimeout(function(){ map.invalidateSize(); }, 1000);
  }
  if(document.readyState === 'complete') init();
  else window.addEventListener('load', init);
</script></body></html>
""".trimIndent()
