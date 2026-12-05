package com.ankit.cardvault.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.ankit.cardvault.R
import com.ankit.cardvault.data.Card
import com.ankit.cardvault.data.CardBrand
import com.ankit.cardvault.data.CardHolderName
import com.ankit.cardvault.data.CardRepository
import com.ankit.cardvault.data.BankMemory
import com.ankit.cardvault.data.BinDatabase
import com.ankit.cardvault.data.IssuerLookup
import com.ankit.cardvault.data.Luhn
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.Calendar
import java.util.UUID

class AddCardActivity : AppCompatActivity() {

    private lateinit var repo: CardRepository
    private var existing: Card? = null

    private lateinit var tilNumber: TextInputLayout
    private lateinit var tilExpiry: TextInputLayout
    private lateinit var tilCvv: TextInputLayout
    private lateinit var tilHolder: TextInputLayout

    private lateinit var inputNumber: TextInputEditText
    private lateinit var inputExpiry: TextInputEditText
    private lateinit var inputCvv: TextInputEditText
    private lateinit var inputHolder: TextInputEditText
    private lateinit var inputNickname: TextInputEditText
    private lateinit var inputBank: TextInputEditText

    private var reformatting = false

    private val prefs by lazy { getSharedPreferences("cardvault", Context.MODE_PRIVATE) }

    private val scanLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val data = result.data ?: return@registerForActivityResult
            val pan = data.getStringExtra(ScanCardActivity.EXTRA_PAN)
                ?: return@registerForActivityResult

            val month = data.getIntExtra(ScanCardActivity.EXTRA_MONTH, 0)
            val year = data.getIntExtra(ScanCardActivity.EXTRA_YEAR, 0)
            val holder = data.getStringExtra(ScanCardActivity.EXTRA_HOLDER)

            inputNumber.setText(CardBrand.format(pan, CardBrand.of(pan)))
            val hasExpiry = month in 1..12 && year >= 2000
            if (hasExpiry) {
                inputExpiry.setText("%02d/%02d".format(month, year % 100))
            }
            if (!holder.isNullOrBlank()) {
                inputHolder.setText(CardHolderName.normalizeEmv(holder))
            }
            val issuerLabel = data.getStringExtra(ScanCardActivity.EXTRA_ISSUER_LABEL)
            val issuerUrl = data.getStringExtra(ScanCardActivity.EXTRA_ISSUER_URL)
            if (inputBank.text.isNullOrBlank()) {
                IssuerLookup.suggest(
                    issuerUrl,
                    issuerLabel,
                    BinDatabase.bankFor(this, pan),
                    BankMemory.recall(this, pan)
                )?.let { inputBank.setText(it) }
            }
            inputCvv.requestFocus()
            Toast.makeText(
                this,
                if (hasExpiry) R.string.scanned else R.string.scanned_partial,
                Toast.LENGTH_SHORT
            ).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_card)

        repo = CardRepository.get(this)
        existing = intent.getStringExtra(EXTRA_ID)?.let { repo.find(it) }

        tilNumber = findViewById(R.id.tilNumber)
        tilExpiry = findViewById(R.id.tilExpiry)
        tilCvv = findViewById(R.id.tilCvv)
        tilHolder = findViewById(R.id.tilHolder)

        inputNumber = findViewById(R.id.inputNumber)
        inputExpiry = findViewById(R.id.inputExpiry)
        inputCvv = findViewById(R.id.inputCvv)
        inputHolder = findViewById(R.id.inputHolder)
        inputNickname = findViewById(R.id.inputNickname)
        inputBank = findViewById(R.id.inputBank)

        val pickBank = View.OnClickListener { pickBank() }
        inputBank.setOnClickListener(pickBank)

        findViewById<MaterialToolbar>(R.id.toolbar).apply {
            title = getString(if (existing == null) R.string.add_card else R.string.edit_card)
            setNavigationOnClickListener { finish() }
        }

        installNumberFormatter()
        installExpiryFormatter()
        prefill()
        if (existing == null && inputHolder.text.isNullOrBlank()) {
            prefs.getString(KEY_HOLDER, null)?.let { inputHolder.setText(it) }
        }
        updateBrandHint()

        findViewById<MaterialButton>(R.id.saveButton).setOnClickListener { save() }
        findViewById<MaterialButton>(R.id.scanButton).setOnClickListener {
            scanLauncher.launch(Intent(this, ScanCardActivity::class.java))
        }
    }

    private fun prefill() {
        val card = existing ?: return
        inputNickname.setText(card.nickname)
        inputBank.setText(card.bank)
        inputHolder.setText(card.holderName)
        inputNumber.setText(CardBrand.format(card.number, card.brand))
        inputExpiry.setText(card.expiryMmYy)
        inputCvv.setText(card.cvv)
    }

    private fun installNumberFormatter() {
        inputNumber.addTextChangedListener(object : SimpleWatcher() {
            override fun afterTextChanged(s: Editable) {
                if (reformatting) return
                reformatting = true
                try {
                    val digits = s.toString().filter { it.isDigit() }.take(19)
                    val formatted = CardBrand.format(digits, CardBrand.of(digits))
                    s.replace(0, s.length, formatted)
                    // The field's key listener may have dropped characters we
                    // inserted, so never trust `formatted.length` here.
                    inputNumber.setSelection(minOf(formatted.length, s.length))
                    tilNumber.error = null
                    updateBrandHint()
                    suggestBankFromBin(digits)
                } finally {
                    reformatting = false
                }
            }
        })
    }

    private fun installExpiryFormatter() {
        inputExpiry.addTextChangedListener(object : SimpleWatcher() {
            override fun afterTextChanged(s: Editable) {
                if (reformatting) return
                reformatting = true
                try {
                    val digits = s.toString().filter { it.isDigit() }.take(4)
                    val formatted = when {
                        digits.length <= 2 -> digits
                        else -> digits.substring(0, 2) + "/" + digits.substring(2)
                    }
                    s.replace(0, s.length, formatted)
                    inputExpiry.setSelection(minOf(formatted.length, s.length))
                    tilExpiry.error = null
                } finally {
                    reformatting = false
                }
            }
        })
    }

    private fun updateBrandHint() {
        val digits = inputNumber.text?.toString()?.filter { it.isDigit() }.orEmpty()
        tilNumber.helperText = if (digits.length >= 2) CardBrand.of(digits).label else null
    }

    /**
     * Typing the number by hand should be just as automatic as scanning it:
     * once six digits are in, resolve the bank. An existing value (yours, or one
     * from the chip) is never overwritten.
     */
    private fun suggestBankFromBin(digits: String) {
        if (digits.length < 6) return
        if (!inputBank.text.isNullOrBlank()) return
        BinDatabase.bankFor(this, digits)?.let { inputBank.setText(it) }
    }

    /** Single-choice list instead of an auto-complete dropdown: predictable
     *  layout, and the field looks identical to the others. */
    private fun pickBank() {
        val banks = resources.getStringArray(R.array.banks)
        val items = Array(banks.size + 1) { index ->
            if (index < banks.size) banks[index] else getString(R.string.bank_other)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.bank_label)
            .setItems(items) { _, which ->
                if (which < banks.size) {
                    inputBank.setText(banks[which])
                } else {
                    promptCustomBank()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun promptCustomBank() {
        val field = EditText(this).apply {
            setText(inputBank.text)
            setHint(R.string.bank_label)
            setSelection(text?.length ?: 0)
        }
        val container = FrameLayout(this).apply {
            val horizontal = (24 * resources.displayMetrics.density).toInt()
            setPadding(horizontal, 0, horizontal, 0)
            addView(field)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.bank_other)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                inputBank.setText(field.text?.toString()?.trim().orEmpty())
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun save() {
        val digits = inputNumber.text?.toString()?.filter { it.isDigit() }.orEmpty()
        val expiryDigits = inputExpiry.text?.toString()?.filter { it.isDigit() }.orEmpty()
        val cvv = inputCvv.text?.toString()?.trim().orEmpty()
        val holder = inputHolder.text?.toString()?.trim().orEmpty()
        val bank = inputBank.text?.toString()?.trim().orEmpty()

        if (!Luhn.isValid(digits)) {
            tilNumber.error = getString(R.string.err_number)
            return
        }
        if (expiryDigits.length != 4) {
            tilExpiry.error = getString(R.string.err_expiry)
            return
        }

        val month = expiryDigits.substring(0, 2).toIntOrNull() ?: 0
        val yearShort = expiryDigits.substring(2).toIntOrNull() ?: 0
        val year = 2000 + yearShort

        if (month !in 1..12) {
            tilExpiry.error = getString(R.string.err_expiry)
            return
        }
        val now = Calendar.getInstance()
        val currentYear = now.get(Calendar.YEAR)
        val currentMonth = now.get(Calendar.MONTH) + 1
        if (year < currentYear || (year == currentYear && month < currentMonth)) {
            tilExpiry.error = getString(R.string.err_expired)
            return
        }
        if (year > currentYear + 30) {
            tilExpiry.error = getString(R.string.err_expiry)
            return
        }

        val brand = CardBrand.of(digits)
        if (cvv.length !in 3..4) {
            tilCvv.error = getString(R.string.err_cvv)
            return
        }
        if (brand == CardBrand.AMEX && cvv.length != 4) {
            tilCvv.error = getString(R.string.err_cvv)
            return
        }
        if (holder.isBlank()) {
            tilHolder.error = getString(R.string.err_holder)
            return
        }

        val nickname = inputNickname.text?.toString()?.trim().orEmpty()

        val card = Card(
            id = existing?.id ?: UUID.randomUUID().toString(),
            nickname = nickname,
            bank = bank,
            holderName = holder,
            number = digits,
            expiryMonth = month,
            expiryYear = year,
            cvv = cvv
        )

        try {
            if (existing == null) repo.add(card) else repo.update(card)
        } catch (t: Throwable) {            Log.e(TAG, "Could not persist card", t)
            Toast.makeText(
                this,
                getString(R.string.save_failed, t.message ?: t.javaClass.simpleName),
                Toast.LENGTH_LONG
            ).show()
            return
        }

        Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
        prefs.edit().putString(KEY_HOLDER, holder).apply()
        BankMemory.remember(this, digits, bank)
        finish()
    }
    /** TextWatcher with all methods optional so call sites stay small. */
    private abstract class SimpleWatcher : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
    }

    companion object {
        private const val TAG = "CardVault-AddCard"
        private const val EXTRA_ID = "card_id"
        private const val KEY_HOLDER = "default_holder"

        fun editIntent(context: Context, cardId: String): Intent =
            Intent(context, AddCardActivity::class.java).putExtra(EXTRA_ID, cardId)
    }
}
