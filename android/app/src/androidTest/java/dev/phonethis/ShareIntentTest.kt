package dev.phonethis

import android.content.Intent
import android.net.Uri
import android.text.SpannableString
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.phonethis.ui.sharedUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShareIntentTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val url = "https://youtu.be/example?t=30"

    private fun share(type: String = "text/plain") =
        Intent(Intent.ACTION_SEND).setPackage(context.packageName).setType(type)

    @Test fun onlyOffersPhoneThisForSingleTextShares() {
        val pm = context.packageManager
        assertEquals(MainActivity::class.java.name, share().resolveActivity(pm)?.className)
        assertNull(share("video/mp4").resolveActivity(pm))
        assertNull(share().setAction(Intent.ACTION_SEND_MULTIPLE).resolveActivity(pm))
    }

    @Test fun acceptsStyledTextAndIgnoresUntrustedTitlesAndAttachments() {
        val intent = share().putExtra(Intent.EXTRA_TITLE, "https://example.org/wrong")
            .putExtra(Intent.EXTRA_STREAM, Uri.parse("content://example/video"))
        assertNull(intent.sharedUrl())
        intent.putExtra(Intent.EXTRA_TEXT, SpannableString("Video\n$url"))
        assertEquals(url, intent.sharedUrl())
        assertNull(share("video/mp4").putExtra(Intent.EXTRA_TEXT, url).sharedUrl())
        assertNull(Intent(Intent.ACTION_VIEW).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).sharedUrl())
    }
}
