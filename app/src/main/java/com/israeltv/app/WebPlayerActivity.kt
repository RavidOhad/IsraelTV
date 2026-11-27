package com.israeltv.app

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity

/**
 * מציג את עמוד השידור החי באתר הרשמי של הערוץ (לערוצים בלי קישור ישיר, או כגיבוי).
 * אחרי שהעמוד נטען, מנסים למתוח את נגן הווידאו על כל המסך ולהפעיל אותו.
 */
class WebPlayerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_INDEX = "index"

        private const val FULLSCREEN_JS = """
            (function() {
              function go() {
                var v = document.querySelector('video');
                if (!v) return false;
                v.muted = false;
                v.setAttribute('playsinline', '');
                var s = v.style;
                s.position = 'fixed'; s.top = '0'; s.left = '0';
                s.width = '100vw'; s.height = '100vh';
                s.zIndex = '2147483647'; s.background = '#000'; s.objectFit = 'contain';
                document.body.style.overflow = 'hidden';
                var p = v.play(); if (p && p.catch) p.catch(function(){});
                return true;
              }
              var n = 0;
              var t = setInterval(function() { if (go() || ++n > 40) clearInterval(t); }, 750);
            })();
        """
    }

    private lateinit var web: WebView
    private lateinit var root: FrameLayout
    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var index = 0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        index = intent.getIntExtra(EXTRA_INDEX, 0)

        root = FrameLayout(this).apply { keepScreenOn = true }
        web = WebView(this)
        root.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            userAgentString = PlayerActivity.USER_AGENT
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = false
            override fun onPageFinished(view: WebView, url: String?) {
                view.evaluateJavascript(FULLSCREEN_JS, null)
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            // נדרש לשידורים מוגנים (DRM) באתרים מסוימים
            override fun onPermissionRequest(request: PermissionRequest) {
                val allowed = request.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
                if (allowed.isNotEmpty()) request.grant(allowed.toTypedArray()) else request.deny()
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                customView = view
                customCallback = callback
                root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                web.visibility = View.GONE
            }

            override fun onHideCustomView() {
                customView?.let { root.removeView(it) }
                customView = null
                customCallback?.onCustomViewHidden()
                web.visibility = View.VISIBLE
            }
        }

        web.loadUrl(intent.getStringExtra(EXTRA_URL) ?: "about:blank")
    }

    private fun switchTo(newIndex: Int) {
        val list = ChannelRepository.channels
        if (list.isEmpty()) return
        startActivity(Intent(this, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_INDEX, (newIndex + list.size) % list.size))
        finish()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP -> { switchTo(index + 1); return true }
            KeyEvent.KEYCODE_CHANNEL_DOWN -> { switchTo(index - 1); return true }
            KeyEvent.KEYCODE_BACK -> {
                if (customView != null) { web.webChromeClient?.onHideCustomView(); return true }
                finish(); return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() { super.onPause(); web.onPause() }
    override fun onResume() { super.onResume(); web.onResume() }
    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }
}
