package com.ankit.cardvault.autofill

import android.app.assist.AssistStructure
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.util.Log
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import com.ankit.cardvault.R
import com.ankit.cardvault.data.Card
import com.ankit.cardvault.data.CardRepository

/**
 * Presents the stored cards as autofill options whenever the foreground app
 * shows something that looks like a credit card form.
 *
 * Each dataset's label includes the package that will receive the data, so you
 * can see exactly who is asking before you tap a card.
 */
class CardAutofillService : AutofillService() {

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        try {
            val structure: AssistStructure? = request.fillContexts.lastOrNull()?.structure
            if (structure == null) {
                note("fill request with no structure")
                callback.onSuccess(null)
                return
            }

            val targetPackage = structure.activityComponent?.packageName

            // Never offer our own fields.
            if (targetPackage == packageName) {
                callback.onSuccess(null)
                return
            }

            val fields = CardFieldDetector.detect(structure)
            note("request from ${targetPackage ?: "?"}: fields=[${fields.describe()}]")

            if (!fields.worthFilling) {
                note("declined: no card number or expiry field recognised")
                callback.onSuccess(null)
                return
            }

            val repository = CardRepository.get(this)
            val cards = repository.all()
            if (repository.loadError != null) {
                note("vault could not be decrypted: ${repository.loadError}")
            }
            if (cards.isEmpty()) {
                note("declined: vault is empty")
                callback.onSuccess(null)
                return
            }

            val response = FillResponse.Builder()
            var added = 0
            for (card in cards) {
                val dataset = buildDataset(card, fields, targetPackage) ?: continue
                response.addDataset(dataset)
                added++
            }

            if (added == 0) {
                note("declined: none of ${cards.size} card(s) matched the detected fields")
                callback.onSuccess(null)
                return
            }

            note("offered $added dataset(s) from ${cards.size} card(s)")
            callback.onSuccess(response.build())
        } catch (t: Throwable) {
            note("error: ${t.javaClass.simpleName}: ${t.message}")
            Log.e(TAG, "onFillRequest failed", t)
            callback.onFailure(t.message ?: t.javaClass.simpleName)
        }
    }

    private fun buildDataset(
        card: Card,
        fields: CardFields,
        targetPackage: String?
    ): Dataset? {
        val presentation = RemoteViews(packageName, R.layout.autofill_dataset).apply {
            val name = if (card.bank.isNotBlank()) card.bank else card.brand.label
            setTextViewText(R.id.dataset_title, "$name •••• ${card.last4}")
            setTextViewText(
                R.id.dataset_subtitle,
                if (targetPackage != null) "Fill into $targetPackage" else card.displayName()
            )
        }

        val builder = Dataset.Builder(presentation)
        var values = 0

        fields.number?.let {
            builder.setValue(it, AutofillValue.forText(card.number))
            values++
        }
        fields.expiryDate?.let {
            builder.setValue(it, AutofillValue.forText(card.expiryMmYy))
            values++
        }
        fields.expiryMonth?.let {
            builder.setValue(it, AutofillValue.forText("%02d".format(card.expiryMonth)))
            values++
        }
        fields.expiryYear?.let {
            builder.setValue(it, AutofillValue.forText("%04d".format(card.expiryYear)))
            values++
        }
        fields.expiryDay?.let {
            builder.setValue(it, AutofillValue.forText("01"))
            values++
        }
        fields.securityCode?.let {
            if (card.cvv.isNotBlank()) {
                builder.setValue(it, AutofillValue.forText(card.cvv))
                values++
            }
        }
        fields.holderName?.let {
            if (card.holderName.isNotBlank()) {
                builder.setValue(it, AutofillValue.forText(card.holderName))
                values++
            }
        }

        return if (values > 0) builder.build() else null
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        // Saving from other apps into the vault is deliberately not supported;
        // cards are only ever added from inside the app itself.
        callback.onSuccess()
    }

    private fun note(line: String) {
        AutofillDiagnostics.record(line)
        Log.d(TAG, line)
    }

    private companion object {
        const val TAG = "CardVault-Autofill"
    }
}
