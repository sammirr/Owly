package com.owly.parent

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Real xəritə — WebView + Leaflet + CartoDB dark döşəmələri (API açarı lazım deyil).
 * Uşağın koordinatını mərkəzdə göstərir, marker qoyur.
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
                setBackgroundColor(0xFF0C1726.toInt())
            }
        },
        update = { wv ->
            val html = """
                <!DOCTYPE html><html><head>
                <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
                <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
                <style>html,body,#m{height:100%;margin:0;background:#0c1726}</style>
                </head><body><div id="m"></div>
                <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
                <script>
                  var map = L.map('m', {zoomControl:false, attributionControl:false}).setView([$lat,$lng], 15);
                  L.tileLayer('https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png',{maxZoom:19}).addTo(map);
                  var icon = L.divIcon({className:'', html:'<div style="width:22px;height:22px;border-radius:50% 50% 50% 0;transform:rotate(-45deg);background:#fbbf24;box-shadow:0 4px 10px rgba(0,0,0,.5)"></div>', iconSize:[22,22], iconAnchor:[11,22]});
                  L.marker([$lat,$lng],{icon:icon}).addTo(map);
                </script></body></html>
            """.trimIndent()
            wv.loadDataWithBaseURL("https://owly.map/", html, "text/html", "utf-8", null)
        }
    )
}
