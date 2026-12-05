# CardVault

A personal, sideload-only Android app that stores your credit cards locally and
offers them as an **Android Autofill provider** whenever another app shows a
card form.

**Download:** [CardVault-debug.apk](https://github.com/Ankit-Kumar4/CardVault/raw/main/CardVault-debug.apk) (~6.9 MB, debug-signed) — copy to your phone and open it (see [Install](#install)).

---

## What it does

- **Tap to read**: hold a contactless card on the back of the phone and the app
  reads the card number, expiry date and cardholder name straight from the chip.
- **Manual entry** also works: number (Luhn-checked), expiry, CVV, name, nickname.
- Brand is detected from the BIN (Visa, Mastercard, Amex, RuPay, UnionPay, …) and
  the number is grouped the way that brand is normally printed.
- The vault is one **AES-256-GCM** blob encrypted with a key in the Android
  Keystore (`filesDir/cards.enc`). The key never leaves the device.
- App opens behind biometric / device PIN.
- Registers as an **Autofill Service** (`minSdk 26`). In any card form, the
  autofill popup lists your cards. Each suggestion is labelled
  `Visa •••• 4242` and `Fill into <package>` so you see who receives it first.
- No cloud, no analytics, no network permission, `allowBackup=false`.

## How the NFC read works

An EMV contactless card is a small computer that answers APDUs. The app drives
the same sequence a payment terminal does, minus the payment:

```
SELECT PPSE (2PAY.SYS.DDF01)
  -> SELECT AID (e.g. A0000000031010 for Visa)
    -> GET PROCESSING OPTIONS  (with a PDOL built from terminal defaults)
      -> READ RECORD           (for each entry in the AFL)
```

`READ RECORD` returns **tag `57`, Track 2 Equivalent Data**, which holds the PAN
and expiry in the clear. A terminal needs those to build the authorisation
request, so they are not secret on the chip. The app parses the nibble stream
(`PAN 'D' YYMM service-code discretionary`) and also accepts tags `5A`
(Application PAN), `5F24` (expiry) and `5F20` (cardholder name, `SURNAME/FIRST`).

**The CVV2 is not on the chip.** It is printed on the plastic only, so that one
field is always typed.

The **cardholder name** comes from tag `5F20` or, when that is absent, from
**Track 1 (`0x56`)** which carries it between two `^` separators
(`B<pan>^DOE/JOHN^…`). Unlike the PAN both are *optional*. When present the name
is encoded ISO/IEC 7813 style — `DOE/JOHN` — and is rewritten to `John Doe`.
When neither tag is present the field stays empty and you type it once; it is
then remembered as your default for the next card and reused by autofill.

What this is *not*: it never asks the issuer for a cryptogram, never authorises
a transaction, and cannot be used to pay.

## What it cannot do

- **It cannot fill every app.** The Autofill Framework is opt-in per app.
  Banking and payment apps commonly set `importantForAutofill="no"` or
  `FLAG_SECURE`, and those will never show suggestions. There is no honest
  workaround short of an Accessibility Service, which can read everything on your
  screen — deliberately not included.
- **It cannot make a phone tap pay.** Phone-tap payments send a network token
  (DPAN) generated inside a secure element with issuer keys. A third-party app
  cannot obtain those keys or the tokenization certification.

## Install

**Straight from the phone (easiest):** open
[CardVault-debug.apk](https://github.com/Ankit-Kumar4/CardVault/raw/main/CardVault-debug.apk)
in your phone's browser, download it, then tap the file. Android will ask you to
allow *Install unknown apps* for the browser/Downloads app — accept, then tap
**Install**. Requires Android 8.0 (API 26) or newer.

**With adb (from a computer):**

```bash
adb install -r CardVault-debug.apk
```

> The APK is **debug-signed**, so Android/Play Protect may warn that the app is
> from an unknown developer. That is expected for a sideload-only app. Do not
> install it on a device you don't control.

Then:

1. Open **CardVault** → unlock → **Add card** → **Scan card with NFC**, hold the
   card on the back of the phone, then type the CVV.
2. Tap the yellow banner (or ⋮ → *Autofill settings*) and select **CardVault** as
   the autofill service.
3. In a shopping app's checkout, tap a card field and pick your card.

## Security notes — read this

- The Keystore key is intentionally **not** bound to user authentication, because
  the autofill service must decrypt while another app is foregrounded. While the
  phone is unlocked, code running as this app can decrypt the vault.
- Any app that shows a fake card form can receive a card if you tap the
  suggestion. The `Fill into <package>` label is your check. Only fill into apps
  you trust.
- Cards are lost on reinstall: the Keystore key dies with the app and
  `allowBackup` is off by design.
- Storing PAN + CVV on a device is not PCI-DSS compliant. This is a personal app
  for your own data and cannot be published to Play Store as-is.

### Bank name

There is **no standard EMV tag for the issuing bank**, so the app resolves it
from four sources, strongest first:

1. **What you told it** — the bank you saved for this BIN, remembered locally.
2. **Chip hints** — `5F50` Issuer URL and `9F12` Application Preferred Name.
3. **Bundled BIN table** — 8,939 Indian issuer ranges → 524 banks, resolved from
   the first six digits of the card number. This is what makes it automatic.
4. **Manual pick** — a dropdown of 23 common banks, always available to override.

Cards are titled by **bank** (`HDFC Bank`), then nickname (`Travel card`), then
scheme + last four as a last resort. The scheme still appears as the pill on the
right, which is where Visa/Mastercard/RuPay belongs.

The Bank field is a read-only input that opens a **single-choice dialog** with
the common banks plus *Other…*. It is deliberately not an `AutoCompleteTextView`:
a Material auto-complete inside an outlined `TextInputLayout` loses the hint
cutout and text inset on some devices, leaving the label and text flush against
the border.

Only the six-digit issuer prefix is ever stored or compared — never the account
number.

## Data attribution

`app/src/main/assets/bins_in.txt` is the Indian subset of
[Techbuddie-Solutions/binlist-data](https://github.com/Techbuddie-Solutions/binlist-data),
licensed **CC BY 4.0**, itself a merge of `iannuttall/binlist-data` and
`venelinkochev/bin-list-data`. Only `alpha_2 == "IN"` rows are included, with
issuer names normalised for display. The notice travels with the asset in
`app/src/main/assets/NOTICE-bin-data.txt`.

It is aggregated public data: BIN ranges get reassigned, banks merge, and new
ranges are issued constantly. A miss returns nothing rather than guessing.

## Look and feel

Editorial, not "app template". Warm paper, ink type, hairline rules, one accent:

- **Palette** — paper `#F6F4EF`, ink `#14161A`, secondary `#4A4F55`, hairline
  `#E5E1D7`, single accent `#14532D`. No blobs, no full-screen gradients.
- **Floating glass header** — the title bar is a translucent white gradient panel
  with a hairline, 24dp corners and a shadow, floating over the content. Icon
  buttons are 40dp translucent circles with dark ink glyphs; the overflow is a
  horizontal three-dot, not the stock vertical one. The autofill notice sits
  inside the same glass surface, so it grows as one piece.
- **Type** — a serif for screen titles (`Cards`, the scan prompt), sans for body,
  monospace with letter-spacing for card numbers, and small-caps 11sp labels
  (`EXPIRES 12/29 · JOHN DOE`) for metadata.
- **Structure** — the cards live in a **bottom-anchored fanned deck**, inset above
  the FAB. **Swipe up** (or tap *All cards*) and the handover happens in a single
  frame: the list copies are already sitting in the deck slots when the deck
  itself is hidden, so nothing can be left behind in the stack and there is no
  flash. Each card then lifts into its slot — 380 ms, 28 ms stagger, Material
  standard easing — so the stack drains quickly rather than a card hanging at the
  bottom. **Swipe down** (or tap *Hide*) sends them back in reverse order and the
  deck fills up as they land.
- **Actions** — a circular accent FAB with a plus, bottom-right, floating over the
  content. Secondary actions are soft accent-tinted, never another outlined box
  that reads like a field.
- **Card actions** — **the only way to edit or delete is to swipe a card left**
  in the expanded list, which reveals **Edit** and **Delete**; delete asks for
  confirmation. Tapping a card does nothing, and long-press is not wired, so you
  can't navigate away by accident. In the deck, tapping a peeking card brings it
  forward and tapping the front card expands the list — neither edits.
- **Autofill suggestion** — a neutral row that sits inside the system popup like a
  native option: 16dp system padding, a 22dp line-art card icon, two lines of
  text. It carries its **own opaque surface** on purpose: an OEM autofill popup
  can render light while the system is in dark mode, so a `-night` layout would
  pick near-white text for a white popup and the title would vanish. Fixed dark
  text on a fixed light row is legible in every combination.
- **Light and dark** — `values-night/colors.xml` swaps the whole palette (paper →
  `#111316`, ink → `#ECEDEF`, accent → `#6FD79B`), the theme follows the system
  by default, and the header has a half-disc toggle that pins light or dark.
- **Contrast** — body/secondary greys are ~4.5:1 or better on paper; metadata is
  12sp (not 11sp all-caps), hints 13sp, and the APDU trace 11sp with line spacing.

The screenshot tests render each screen with Robolectric's native graphics into
`<tmp>/cardvault-screens/`, so the layout can be checked without an emulator.

## Verified

`./gradlew testDebugUnitTest` — 73/73 passing.

Parsing tests (16):
- BER-TLV parsing (two-byte tags, long-form lengths, consecutive entries)
- Track 2 parsing → PAN + expiry
- **Track 1 parsing → cardholder name** (the fallback when `5F20` is absent)
- Descending into `0x70` record templates
- Luhn validation, brand detection (incl. the RuPay/Discover `65` collision)
- Cardholder name normalisation

Full-flow simulation tests, driving the reader against a scripted card (9):
- Complete Visa read: `PPSE → SELECT AID → GPO → READ RECORD`
- PPSE rejected → known-AID fallback still succeeds
- GPO rejected (`6985`) → automatic retry with an empty PDOL
- PAN from tag `5A` + expiry from `5F24`
- PAN only, no expiry → partial result kept, not discarded
- Missing AFL → record sweep recovers the data
- Total failure → exception carries a usable APDU trace
- **`9F12` / `5F50` issuer hints captured when present, absent otherwise**

Issuer-lookup tests (8):
- `www.hdfcbank.com` → HDFC Bank, `onlinesbi.sbi` → State Bank of India
- `VISA CREDIT`, `MASTERCARD`, `PLATINUM DEBIT` rejected as bank names
- unknown but meaningful names preserved
- learned bank beats the chip and the BIN table
- issuer URL beats preferred name; BIN table used only when the chip is silent

BIN table tests (3):
- `421424…` → HDFC Bank, `405533…` → ICICI Bank, `406228…` → Axis Bank
- unknown/short PAN → null
- bundled table really is populated (>5000 ranges)

Bank memory + display tests (6):
- BIN → bank remembered across cards that share the prefix
- blank banks and short PANs ignored
- card title prefers nickname, then bank, then scheme + last four
- bank survives the encrypted JSON round trip

Field-detection tests (6):
- snake_case ids: `card_number`, `security_code`, `card_cvv`, `name_on_card`
- camelCase ids: `cardNumber`, `securityCode`, `expMonth`, `cardHolderName`
- HTML attributes: `cc-number`, `cc-csc`, `cc-exp-month`, `cc-name`
- plain English hints: `Card number`, `MM/YY`, `Name on card`
- unrelated fields (`email`, `password`, `phone number`) are not matched

UI tests (9):
- Manual entry keeps grouping, inserts the expiry slash, never puts the caret
  past the end of the text, survives deletion and over-long paste
- Main / add-card / scan screens inflate with the glass theme
- The autofill suggestion item inflates
- All screens render to PNG (screenshot tests)

## Autofill troubleshooting

**⋮ → Autofill diagnostics** shows whether CardVault is the active autofill
service, how many cards are stored, and a timestamped log of every fill request:

```
13:42:10  request from com.flipkart.android: fields=[number expiry cvv]
13:42:10  offered 2 dataset(s) from 2 card(s)
```

If it says `declined: no card number or expiry field recognised`, the form uses
names the detector does not know yet — send me that line together with the app
name. If it says nothing at all, CardVault is not the selected autofill service.

`adb logcat -s CardVault-Autofill` shows the same log.

## If a card still fails

The scan screen now shows the **APDU trace** on failure (tap and hold to copy):
status words for every SELECT / GPO / READ. That tells us exactly where the
conversation died:

| Trace shows | Meaning |
|---|---|
| `SELECT PPSE: SW=6A82` | Card has no PPSE; known-AID fallback is used, often fine |
| `GPO ... SW=6985` | Card rejected terminal data; empty-PDOL retry follows |
| `READ 1/1: SW=6A83` | Record not present; another SFI/record pair may hold it |
| `... SW=6A81` | Card is blocked / requires contact |
| `... TagLostException` | RF link dropped — the card never answered. Reduce distance, remove the case, keep the card still; the screen retries automatically on the next tap |
| No APDU lines at all | Tag detected but not ISO-DEP |

`adb logcat -s CardVault-EMV` shows the same trace plus the PAN's last four
digits on success.

## Project layout

```
CardVault/
├── app/src/main/java/com/ankit/cardvault/
│   ├── data/          Card model, brand/Luhn, Keystore crypto, repository
│   ├── nfc/           TLV parser + EmvReader (APDU / PPSE / GPO / READ RECORD)
│   ├── autofill/      Field detector + AutofillService
│   └── ui/            Main list, add/edit form, NFC scan screen, adapter
├── app/src/test/      JVM unit tests for the parsing logic
└── app/build.gradle.kts
```

## Build

```bash
export JAVA_HOME=/home/ankit/.local/share/android-toolchain/jdk
export ANDROID_HOME=/home/ankit/.local/share/android-toolchain/sdk
cd CardVault
./gradlew assembleDebug
```

Or open the folder in Android Studio (AGP 8.7.3, Kotlin 2.0.21, compileSdk 34,
minSdk 26).

## Possible next steps

- OCR fallback (ML Kit) for cards whose chip does not expose the PAN.
- Per-fill biometric confirmation via `Dataset.setAuthentication`.
- An allowlist of packages allowed to receive card data.
