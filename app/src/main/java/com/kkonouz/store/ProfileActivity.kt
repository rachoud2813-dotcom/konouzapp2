package com.kkonouz.store

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.kkonouz.store.databinding.ActivityProfileBinding
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Read-only profile card (name, username, e-mail, registration date) from the account API. Editing the data and
 * managing the delivery addresses stay on the website page (EasyStore owns them), opened by the edit button.
 */
class ProfileActivity : AppCompatActivity() {

    private lateinit var b: ActivityProfileBinding

    private val loginLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) load() else finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(b.root)

        NavBar.setup(this, R.id.nav_account)
        b.btnBack.setOnClickListener { finish() }
        b.btnEdit.setOnClickListener {
            // The website page is opened in the shopping screen; Back from it returns to the account screen.
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra("url", AccountActivity.PROFILE_URL)
                    .putExtra("return_to_account", true)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }

        if (AuthRepository.isLoggedIn()) load() else loginLauncher.launch(Intent(this, AuthWebActivity::class.java))
    }

    private fun load() {
        val cached = AuthRepository.userName().orEmpty()
        b.tvName.text = cached
        b.tvFullName.text = cached.ifEmpty { "—" }
        b.tvError.visibility = View.GONE

        lifecycleScope.launch {
            try {
                val data = ApiClient.get("account", auth = true).getJSONObject("data")
                val name = data.str("name").orEmpty()
                val username = data.str("username").orEmpty()

                b.tvName.text = name
                b.tvFullName.text = name.ifEmpty { "—" }
                b.tvHandle.text = username
                b.tvUsername.text = username.ifEmpty { "—" }
                b.tvEmail.text = data.str("email").orEmpty().ifEmpty { "—" }

                val registered = formatDate(data.str("registered"))
                if (registered != null) {
                    b.tvRegistered.text = registered
                } else {
                    // An older server does not send the date: hide the row instead of showing an empty one.
                    b.rowRegistered.visibility = View.GONE
                }
            } catch (e: ApiException) {
                if (e.code == "session_expired" || e.code == "unauthorized") loginLauncher.launch(Intent(this@ProfileActivity, AuthWebActivity::class.java)) else b.tvError.visibility = View.VISIBLE
            } catch (e: Exception) {
                b.tvError.visibility = View.VISIBLE
            }
        }
    }

    /** "2026-11-19" (or a full ISO date-time) -> "الخميس، 19 نوفمبر 2026" in the app's language; null if unusable. */
    private fun formatDate(raw: String?): String? {
        if (raw.isNullOrEmpty()) return null

        return try {
            val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(raw.take(10)) ?: return null
            SimpleDateFormat("EEEE، d MMMM yyyy", Locale.getDefault()).format(parsed)
        } catch (e: Exception) {
            raw.take(10)
        }
    }
}
