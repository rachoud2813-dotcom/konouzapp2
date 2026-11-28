package com.kkonouz.store

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder

class KonouzApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        ApiClient.init(TokenStore(this))
        AppChrome.install(this)
    }

    /**
     * Cover images go through the same client, so they carry the User-Agent the site's firewall accepts.
     * The SVG decoder renders the category icons bundled in assets/category-icons.
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(Http.client)
            .components { add(SvgDecoder.Factory()) }
            .crossfade(true)
            .build()
}
