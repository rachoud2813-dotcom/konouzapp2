package com.kkonouz.store

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.kkonouz.store.databinding.ActivityAccountBinding
import kotlinx.coroutines.launch

/**
 * Native account centre. Orders and wishlist are native screens over the API; profile/addresses and contact stay
 * on the website (EasyStore owns them), opened in the shopping WebView, which shares the same login.
 */
class AccountActivity : AppCompatActivity() {

    private lateinit var b: ActivityAccountBinding

    private val authLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) showAccount() else finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityAccountBinding.inflate(layoutInflater)
        setContentView(b.root)

        NavBar.setup(this, R.id.nav_account)

        b.rowOrders.setOnClickListener { startActivity(Intent(this, OrdersActivity::class.java)) }
        b.rowWishlist.setOnClickListener { startActivity(Intent(this, WishlistActivity::class.java)) }
        b.rowProfile.setOnClickListener { startActivity(Intent(this, ProfileActivity::class.java)) }
        b.rowContact.setOnClickListener { startActivity(Intent(this, ContactActivity::class.java)) }
        b.rowNotifications.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        }
        b.rowLogout.setOnClickListener { logout() }

        // Always refill the screen (it is rebuilt after a rotation); only ask for the login on a fresh start.
        if (AuthRepository.isLoggedIn()) showAccount() else if (savedInstanceState == null) askLogin()
    }

    private fun askLogin() {
        authLauncher.launch(Intent(this, AuthWebActivity::class.java))
    }

    private fun showAccount() {
        b.tvName.text = AuthRepository.userName().orEmpty()

        lifecycleScope.launch {
            try {
                val data = ApiClient.get("account", auth = true).getJSONObject("data")
                b.tvName.text = data.str("name").orEmpty()
                b.tvEmail.text = data.str("email").orEmpty()
            } catch (e: ApiException) {
                // ApiClient already cleared the tokens when the session really ended.
                if (e.code == "session_expired" || e.code == "unauthorized") askLogin()
            } catch (e: Exception) {
                // Offline: the name stored at login is already shown.
            }
        }
    }

    /** Ends the API session, then the website session (the server redirects to the app home, logged out). */
    private fun logout() {
        lifecycleScope.launch {
            AuthRepository.logout(applicationContext)
            openInShop(WEBLOGOUT_URL)
            finish()
        }
    }

    private fun openInShop(url: String, returnHere: Boolean = false) {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra("url", url)
                .putExtra("return_to_account", returnHere) // Back from the page returns here, not to the home page
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }

    companion object {
        const val PROFILE_URL = "https://kkonouz.com/index.php?option=com_easystore&view=profile"
        private const val WEBLOGOUT_URL = "https://kkonouz.com/index.php?konouz_api=v1/auth/weblogout"
    }
}
