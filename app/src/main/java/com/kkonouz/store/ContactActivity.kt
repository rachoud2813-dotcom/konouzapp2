package com.kkonouz.store

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.lifecycleScope
import com.kkonouz.store.databinding.ActivityContactBinding
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException

/**
 * Native "Contact us" page: address, phones, e-mail, social links (when configured) and a message form that
 * posts to the app API, which e-mails the message to the shop. Tapping a detail opens the phone, mail or map app.
 */
class ContactActivity : AppCompatActivity() {

    private lateinit var b: ActivityContactBinding
    private var sending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityContactBinding.inflate(layoutInflater)
        setContentView(b.root)

        NavBar.setup(this, R.id.nav_account)
        b.btnBack.setOnClickListener { finish() }

        b.tvAddress.text = ContactInfo.ADDRESS
        b.rowAddress.setOnClickListener { openMaps() }
        b.btnMaps.setOnClickListener { openMaps() }

        val phoneRows = listOf(b.rowPhone1 to b.tvPhone1, b.rowPhone2 to b.tvPhone2, b.rowPhone3 to b.tvPhone3)
        phoneRows.forEachIndexed { index, (row, text) ->
            val phone = ContactInfo.PHONES.getOrNull(index)

            if (phone == null) {
                row.visibility = View.GONE
            } else {
                text.text = phone.first
                row.setOnClickListener { open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.second))) }
            }
        }

        b.tvEmailInfo.text = ContactInfo.EMAIL
        b.rowEmail.setOnClickListener { open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + ContactInfo.EMAIL))) }

        addSocial(ContactInfo.FACEBOOK, R.drawable.ic_social_facebook, "Facebook")
        addSocial(ContactInfo.INSTAGRAM, R.drawable.ic_social_instagram, "Instagram")
        addSocial(ContactInfo.LINKEDIN, R.drawable.ic_social_linkedin, "LinkedIn")
        addSocial(ContactInfo.X_TWITTER, R.drawable.ic_social_x, "X")

        // Signed-in customers: the name and e-mail are filled in.
        if (AuthRepository.isLoggedIn()) {
            b.etName.setText(AuthRepository.userName().orEmpty())

            lifecycleScope.launch {
                try {
                    val data = ApiClient.get("account", auth = true).getJSONObject("data")
                    if (b.etEmail.text.isNullOrEmpty()) b.etEmail.setText(data.str("email").orEmpty())
                    if (b.etName.text.isNullOrEmpty()) b.etName.setText(data.str("name").orEmpty())
                } catch (_: Exception) {
                    // The form still works; the customer types the address.
                }
            }
        }

        b.btnSend.setOnClickListener { send() }
    }

    private fun openMaps() {
        // The address is searched in the maps app chosen by the device; no coordinates are guessed.
        open(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(ContactInfo.ADDRESS))))
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            // No app for this action on the device: nothing to do.
        }
    }

    /** A round gold-ringed navy button with the network's icon per configured https address; hidden when none is set. */
    private fun addSocial(url: String, iconRes: Int, name: String) {
        val uri = UrlPolicy.parse(url) ?: return
        if (!uri.scheme.equals("https", ignoreCase = true)) return

        val size = (44 * resources.displayMetrics.density).toInt()
        val gap = (12 * resources.displayMetrics.density).toInt()
        val pad = (11 * resources.displayMetrics.density).toInt()
        val icon = ImageView(this).apply {
            setImageResource(iconRes)
            setBackgroundResource(R.drawable.bg_avatar_gold_ring)
            setPadding(pad, pad, pad, pad)
            ImageViewCompat.setImageTintList(this, android.content.res.ColorStateList.valueOf(Color.WHITE))
            contentDescription = name
            setOnClickListener { open(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
        }

        b.socialRow.addView(icon, LinearLayout.LayoutParams(size, size).apply { marginEnd = gap })
        b.socialBox.visibility = View.VISIBLE
    }

    private fun send() {
        if (sending) return

        val name = b.etName.text.toString().trim()
        val email = b.etEmail.text.toString().trim()
        val subject = b.etSubject.text.toString().trim()
        val message = b.etMessage.text.toString().trim()

        when {
            name.isEmpty() -> return fail(R.string.contact_error_name)
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> return fail(R.string.contact_error_email)
            message.length < 10 -> return fail(R.string.contact_error_message)
        }

        sending = true
        b.btnSend.text = getString(R.string.contact_sending)
        b.btnSend.alpha = 0.7f
        b.tvFormStatus.visibility = View.GONE

        lifecycleScope.launch {
            try {
                ApiClient.post(
                    "contact",
                    JSONObject().put("name", name).put("email", email).put("subject", subject).put("message", message)
                )
                b.etMessage.setText("")
                b.etSubject.setText("")
                status(getString(R.string.contact_sent), ContextCompat.getColor(this@ContactActivity, R.color.ok_text))
            } catch (e: ApiException) {
                fail(if (e.status == 429) R.string.contact_error_limit else R.string.contact_error_send)
            } catch (e: IOException) {
                fail(R.string.contact_error_send)
            } catch (e: Exception) {
                fail(R.string.contact_error_send)
            } finally {
                sending = false
                b.btnSend.text = getString(R.string.contact_send)
                b.btnSend.alpha = 1f
            }
        }
    }

    private fun fail(textRes: Int) = status(getString(textRes), ContextCompat.getColor(this, R.color.danger_text))

    private fun status(text: String, color: Int) {
        b.tvFormStatus.text = text
        b.tvFormStatus.setTextColor(color)
        b.tvFormStatus.visibility = View.VISIBLE
    }
}
