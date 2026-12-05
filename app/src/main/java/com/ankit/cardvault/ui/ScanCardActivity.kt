package com.ankit.cardvault.ui

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.nfc.Tag
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.ankit.cardvault.R
import com.ankit.cardvault.nfc.EmvReader
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground reader-mode screen: waits for an ISO-DEP card, reads its static
 * records and returns the PAN / expiry / cardholder name to the caller.
 *
 * If the RF link drops (TagLostException) the read is abandoned immediately and
 * the screen goes back to listening, so simply holding the card on the phone
 * again retries without the user pressing anything.
 */
class ScanCardActivity : AppCompatActivity(), NfcAdapter.ReaderCallback {

    private val busy = AtomicBoolean(false)

    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var retry: MaterialButton
    private lateinit var traceScroll: ScrollView
    private lateinit var traceView: TextView

    private val nfcAdapter: NfcAdapter?
        get() = getSystemService(NfcManager::class.java)?.defaultAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_scan_card)

        status = findViewById(R.id.status)
        progress = findViewById(R.id.progress)
        retry = findViewById(R.id.retry)
        traceScroll = findViewById(R.id.traceScroll)
        traceView = findViewById(R.id.trace)

        findViewById<MaterialToolbar>(R.id.toolbar).apply {
            title = getString(R.string.scan_card)
            setNavigationOnClickListener { finish() }
        }
        retry.setOnClickListener { startListening() }
    }

    override fun onResume() {
        super.onResume()
        startListening()
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableReaderMode(this)
    }

    private fun startListening() {
        val adapter = nfcAdapter
        if (adapter == null) {
            showFailure(getString(R.string.nfc_missing), null)
            return
        }
        if (!adapter.isEnabled) {
            showFailure(getString(R.string.nfc_disabled), null)
            return
        }

        busy.set(false)
        retry.visibility = View.GONE
        traceScroll.visibility = View.GONE
        traceView.text = ""
        progress.visibility = View.VISIBLE
        status.text = getString(R.string.hold_card)

        val flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        val extras = Bundle().apply {
            // The default presence-check interval (125 ms) is short enough that
            // a weakly coupled card gets torn down mid-transaction on some
            // devices. Two seconds comfortably covers a full record read.
            putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 2000)
        }

        try {
            adapter.enableReaderMode(this, this, flags, extras)
        } catch (t: Throwable) {
            showFailure(t.message ?: getString(R.string.nfc_failed), null)
        }
    }

    override fun onTagDiscovered(tag: Tag) {
        if (!busy.compareAndSet(false, true)) return

        runOnUiThread {
            progress.visibility = View.VISIBLE
            status.text = getString(R.string.reading_card)
        }

        try {
            val result = EmvReader.read(tag)
            runOnUiThread { deliver(result) }
        } catch (t: EmvReader.CardMovedException) {
            Log.w(TAG, "tag lost\n${t.trace}")
            runOnUiThread { onCardMoved(t.trace) }
        } catch (t: EmvReader.EmvReadException) {
            Log.e(TAG, "${t.summary}\n${t.trace}")
            runOnUiThread { showFailure(t.summary, t.trace) }
        } catch (t: Throwable) {
            Log.e(TAG, "Read failed", t)
            runOnUiThread { showFailure(t.message ?: getString(R.string.nfc_failed), null) }
        }
    }

    /** Link dropped mid-read: keep listening so the next tap retries by itself. */
    private fun onCardMoved(trace: String) {
        busy.set(false)
        progress.visibility = View.VISIBLE
        retry.visibility = View.GONE
        status.text = getString(R.string.card_moved)
        traceScroll.visibility = View.VISIBLE
        traceView.text = trace
    }

    private fun deliver(result: EmvReader.Result) {
        Log.i(TAG, "Read PAN ****${result.pan.takeLast(4)}\n${result.trace}")
        val data = Intent().apply {
            putExtra(EXTRA_PAN, result.pan)
            putExtra(EXTRA_MONTH, result.expiryMonth)
            putExtra(EXTRA_YEAR, result.expiryYear)
            putExtra(EXTRA_HOLDER, result.holderName)
            putExtra(EXTRA_LABEL, result.label)
            putExtra(EXTRA_ISSUER_LABEL, result.issuerLabel)
            putExtra(EXTRA_ISSUER_URL, result.issuerUrl)
        }
        setResult(RESULT_OK, data)
        finish()
    }

    private fun showFailure(message: String, trace: String?) {
        busy.set(false)
        progress.visibility = View.GONE
        retry.visibility = View.VISIBLE
        status.text = message

        if (trace.isNullOrBlank()) {
            traceScroll.visibility = View.GONE
        } else {
            traceScroll.visibility = View.VISIBLE
            traceView.text = trace
        }
    }

    companion object {
        private const val TAG = "CardVault-EMV"

        const val EXTRA_PAN = "pan"
        const val EXTRA_MONTH = "month"
        const val EXTRA_YEAR = "year"
        const val EXTRA_HOLDER = "holder"
        const val EXTRA_LABEL = "label"
        const val EXTRA_ISSUER_LABEL = "issuer_label"
        const val EXTRA_ISSUER_URL = "issuer_url"
    }
}
