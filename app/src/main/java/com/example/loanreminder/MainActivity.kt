package com.example.loanreminder

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class LoanEntry(
    val id: Long,
    val kind: String,
    val name: String,
    val mobile: String,
    val amount: Long,
    val first: String,
    val months: Int,
    val installment: Long,
    val source: String,
    val paid: String,
    val note: String,
    val lastRemind: String
)

var keepWebView: WebView? = null

fun clean(s: String): String = s.replace("|", " ").replace("\n", " ").trim()

fun serialize(list: List<LoanEntry>): String = list.joinToString("\n") {
    listOf(
        it.id, it.kind, it.name, it.mobile, it.amount, it.first,
        it.months, it.installment, it.source, it.paid, it.note, it.lastRemind
    ).joinToString("|")
}

fun parseEntries(text: String): List<LoanEntry> =
    text.split("\n").mapNotNull { line ->
        val p = line.split("|")
        if (p.size < 12) {
            null
        } else {
            try {
                val m = p[6].toInt()
                LoanEntry(
                    p[0].toLong(), p[1], p[2], p[3], p[4].toLong(), p[5],
                    m, p[7].toLong(), p[8], p[9].padEnd(m, '0').take(m), p[10], p[11]
                )
            } catch (e: Exception) {
                null
            }
        }
    }

fun saveAll(context: Context, list: List<LoanEntry>) {
    context.getSharedPreferences("loans2", Context.MODE_PRIVATE)
        .edit().putString("data", serialize(list)).apply()
}

fun loadAll(context: Context): List<LoanEntry> {
    val t = context.getSharedPreferences("loans2", Context.MODE_PRIVATE)
        .getString("data", "") ?: ""
    return parseEntries(t)
}

fun parseDate(s: String): Date? {
    return try {
        val f = SimpleDateFormat("dd/MM/yyyy", Locale.US)
        f.isLenient = false
        f.parse(s.trim())
    } catch (e: Exception) {
        null
    }
}

fun fmtDate(d: Date): String = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(d)

fun todayStr(): String = fmtDate(Date())

fun dueOf(e: LoanEntry, k: Int): Date? {
    val d = parseDate(e.first) ?: return null
    val c = Calendar.getInstance()
    c.time = d
    c.add(Calendar.MONTH, k)
    return c.time
}

fun daysTo(d: Date): Int {
    val today = parseDate(todayStr()) ?: return 0
    return TimeUnit.MILLISECONDS.toDays(d.time - today.time).toInt()
}

fun paidCount(e: LoanEntry): Int = e.paid.count { it == '1' }

fun totalPayable(e: LoanEntry): Long = e.installment * e.months

fun remaining(e: LoanEntry): Long = e.installment * (e.months - paidCount(e))

fun nextIndex(e: LoanEntry): Int = e.paid.indexOf('0')

fun nextDays(e: LoanEntry): Int? {
    val i = nextIndex(e)
    if (i < 0) return null
    val d = dueOf(e, i) ?: return null
    return daysTo(d)
}

fun kindLabel(k: String): String = if (k == "GIVEN") "கொடுத்தது" else "வாங்கினது"

fun toast(context: Context, msg: String) {
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}

fun findActivity(context: Context): Activity? {
    var c: Context = context
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

fun reminderText(e: LoanEntry): String {
    val i = nextIndex(e)
    var d = ""
    if (i >= 0) {
        val dd = dueOf(e, i)
        if (dd != null) d = fmtDate(dd)
    }
    return "வணக்கம் " + e.name + ", இந்த மாத தவணை ₹" + e.installment + " (தேதி " + d + ") கட்டவும். நன்றி."
}

fun openSms(context: Context, mobile: String, text: String) {
    try {
        val num = mobile.filter { it.isDigit() || it == '+' }
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + num))
        i.putExtra("sms_body", text)
        context.startActivity(i)
    } catch (e: Exception) {
        toast(context, "SMS ஆப் கிடைக்கலை")
    }
}

fun openWhatsApp(context: Context, mobile: String, text: String) {
    try {
        var num = mobile.filter { it.isDigit() }
        if (num.length == 10) num = "91" + num
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(text)))
        context.startActivity(i)
    } catch (e: Exception) {
        toast(context, "WhatsApp திறக்கலை")
    }
}

fun openDial(context: Context, mobile: String) {
    try {
        val num = mobile.filter { it.isDigit() || it == '+' }
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + num)))
    } catch (e: Exception) {
        toast(context, "அழைக்க முடியலை")
    }
}

fun esc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

fun htmlRow(a: String, b: String): String = "<tr><td>" + a + "</td><td>" + b + "</td></tr>"

fun buildHtml(e: LoanEntry): String {
    val sb = StringBuilder()
    sb.append("<html><head><meta charset=\"utf-8\"><style>")
    sb.append("body{font-family:sans-serif;padding:12px;}")
    sb.append("table{border-collapse:collapse;width:100%;margin-top:10px;}")
    sb.append("td,th{border:1px solid #555;padding:6px;text-align:left;}")
    sb.append("h2{color:#4a3a8a;}")
    sb.append("</style></head><body>")
    sb.append("<h2>").append("கடன் ").append(kindLabel(e.kind)).append(" - ").append(esc(e.name)).append("</h2>")
    sb.append("<table>")
    sb.append(htmlRow("மொபைல்", esc(e.mobile)))
    sb.append(htmlRow("தொகை", "₹" + e.amount))
    sb.append(htmlRow("மாசத் தவணை", "₹" + e.installment + " x " + e.months + " மாசம்"))
    sb.append(htmlRow("மொத்தம்", "₹" + totalPayable(e)))
    sb.append(htmlRow("கட்டினது", "₹" + (e.installment * paidCount(e)) + " (" + paidCount(e) + "/" + e.months + ")"))
    sb.append(htmlRow("மீதம்", "₹" + remaining(e)))
    if (e.note.isNotEmpty()) sb.append(htmlRow("குறிப்பு", esc(e.note)))
    sb.append("</table>")
    sb.append("<h3>மாசவாரி கணக்கு</h3>")
    sb.append("<table><tr><th>#</th><th>தேதி</th><th>தொகை</th><th>நிலை</th></tr>")
    for (k in 0 until e.months) {
        val d = dueOf(e, k)
        val ds = if (d != null) fmtDate(d) else "-"
        val st = if (e.paid.getOrNull(k) == '1') "கட்டியாச்சு ✓" else "பாக்கி"
        sb.append("<tr><td>").append(k + 1).append("</td><td>").append(ds)
        sb.append("</td><td>₹").append(e.installment).append("</td><td>").append(st).append("</td></tr>")
    }
    sb.append("</table>")
    sb.append("<p>தேதி: ").append(todayStr()).append("</p>")
    sb.append("</body></html>")
    return sb.toString()
}

fun printEntry(activity: Activity, e: LoanEntry) {
    val web = WebView(activity)
    web.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView?, url: String?) {
            val v = view ?: return
            val pm = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val jobName = "Loan_" + e.name.replace(" ", "_")
            pm.print(jobName, v.createPrintDocumentAdapter(jobName), PrintAttributes.Builder().build())
        }
    }
    web.loadDataWithBaseURL(null, buildHtml(e), "text/html", "UTF-8", null)
    keepWebView = web
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    App()
                }
            }
        }
    }
}

@Composable
fun App() {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(loadAll(context)) }
    var screen by remember { mutableStateOf("home") }
    var tab by remember { mutableStateOf("GIVEN") }
    var selectedId by remember { mutableStateOf(0L) }

    fun save(list: List<LoanEntry>) {
        entries = list
        saveAll(context, list)
    }

    fun merge(list: List<LoanEntry>) {
        val ids = entries.map { it.id }.toSet()
        save(entries + list.filter { it.id !in ids })
    }

    BackHandler(enabled = screen != "home") {
        screen = "home"
    }

    val cur = if (screen == "detail") entries.firstOrNull { it.id == selectedId } else null

    when {
        screen == "form" -> EntryForm(
            kind = tab,
            onSave = { e ->
                save(entries + e)
                screen = "home"
            },
            onCancel = { screen = "home" }
        )
        cur != null -> DetailScreen(
            e = cur,
            onBack = { screen = "home" },
            onUpdate = { u -> save(entries.map { if (it.id == u.id) u else it }) },
            onDelete = {
                save(entries.filter { it.id != cur.id })
                screen = "home"
            }
        )
        else -> HomeScreen(
            entries = entries,
            tab = tab,
            onTab = { tab = it },
            onOpen = { id ->
                selectedId = id
                screen = "detail"
            },
            onAdd = { screen = "form" },
            onMerge = { list -> merge(list) }
        )
    }
}

@Composable
fun TabButton(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    if (selected) {
        Button(onClick = onClick, modifier = modifier) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier) { Text(label) }
    }
}

@Composable
fun SoonRow(e: LoanEntry, onClick: () -> Unit) {
    val days = nextDays(e) ?: 0
    val text = if (days < 0) "${-days} நாள் தாமதம்" else if (days == 0) "இன்னிக்கு" else "$days நாளில்"
    Card(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(e.name + " (" + kindLabel(e.kind) + ") — ₹" + e.installment, fontWeight = FontWeight.Bold)
            Text(text, color = if (days <= 0) Color(0xFFC62828) else Color(0xFFEF6C00))
        }
    }
}

@Composable
fun EntryCard(e: LoanEntry, onClick: () -> Unit) {
    val days = nextDays(e)
    val status = when {
        nextIndex(e) < 0 -> "முழுசா முடிஞ்சது ✓"
        days == null -> "தேதி தவறு"
        days < 0 -> "${-days} நாள் தாமதம்"
        days == 0 -> "இன்னிக்கு தவணை!"
        else -> "அடுத்த தவணை $days நாளில்"
    }
    val color = when {
        nextIndex(e) < 0 -> Color(0xFF2E7D32)
        days != null && days <= 0 -> Color(0xFFC62828)
        days != null && days <= 3 -> Color(0xFFEF6C00)
        else -> Color.Unspecified
    }
    Card(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(e.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("மீதம் ₹" + remaining(e) + "  •  மாசம் ₹" + e.installment)
            Text("கட்டினது " + paidCount(e) + "/" + e.months)
            Text(status, color = color, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun HomeScreen(
    entries: List<LoanEntry>,
    tab: String,
    onTab: (String) -> Unit,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onMerge: (List<LoanEntry>) -> Unit
) {
    val context = LocalContext.current
    val givenRem = entries.filter { it.kind == "GIVEN" }.sumOf { remaining(it) }
    val takenRem = entries.filter { it.kind == "TAKEN" }.sumOf { remaining(it) }
    val list = entries.filter { it.kind == tab }.sortedBy { nextDays(it) ?: Int.MAX_VALUE }
    val soon = entries.filter { val d = nextDays(it); d != null && d <= 7 }.sortedBy { nextDays(it) ?: 0 }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("கடன் ரிமைண்டர்", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("நமக்கு வர வேண்டியது: ₹$givenRem", fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                Text("நாம கட்ட வேண்டியது: ₹$takenRem", fontWeight = FontWeight.Bold, color = Color(0xFFC62828))
            }
        }
        if (soon.isNotEmpty()) {
            Text("⏰ இந்த வாரம் வர வேண்டிய தவணைகள்", fontWeight = FontWeight.Bold)
            soon.forEach { e -> SoonRow(e) { onOpen(e.id) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TabButton("கொடுத்தது", tab == "GIVEN", { onTab("GIVEN") }, Modifier.weight(1f))
            TabButton("வாங்கினது", tab == "TAKEN", { onTab("TAKEN") }, Modifier.weight(1f))
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
            Text(if (tab == "GIVEN") "+ கடன் கொடுத்தது சேர்" else "+ கடன் வாங்கினது சேர்")
        }
        if (list.isEmpty()) {
            Text("இன்னும் யாரும் சேர்க்கலை")
        }
        list.forEach { e -> EntryCard(e) { onOpen(e.id) } }

        Spacer(Modifier.height(16.dp))
        Text("பாதுகாப்பு (Backup)", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("loans", serialize(entries)))
                    toast(context, "காப்பி ஆச்சு. WhatsApp-ல paste பண்ணி சேமிங்க")
                },
                modifier = Modifier.weight(1f)
            ) { Text("Backup காப்பி") }
            OutlinedButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val t = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                    val parsed = parseEntries(t)
                    if (parsed.isEmpty()) {
                        toast(context, "காப்பி பண்ண டேட்டா இல்ல")
                    } else {
                        onMerge(parsed)
                        toast(context, "" + parsed.size + " பேர் சேர்ந்தாங்க")
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Restore") }
        }
        Text("ஆப்பை நீக்கி மறுபடி போடுறதுக்கு முன்னாடி Backup காப்பி பண்ணி, WhatsApp-ல உங்களுக்கே அனுப்பி வச்சுக்கோங்க.", fontSize = 12.sp)
    }
}

@Composable
fun DetailScreen(e: LoanEntry, onBack: () -> Unit, onUpdate: (LoanEntry) -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OutlinedButton(onClick = onBack) { Text("← பின்னால") }
        Text(e.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("கடன் " + kindLabel(e.kind))
        Text("மொபைல்: " + e.mobile)
        Text((if (e.kind == "GIVEN") "கொடுத்த தொகை" else "வாங்கின தொகை") + ": ₹" + e.amount)
        Text("மாசத் தவணை: ₹" + e.installment + " x " + e.months + " மாசம்")
        Text("மொத்தம்: ₹" + totalPayable(e))
        Text("கட்டினது: ₹" + (e.installment * paidCount(e)) + " (" + paidCount(e) + "/" + e.months + ")")
        Text("மீதம்: ₹" + remaining(e), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        if (e.kind == "GIVEN" && e.source.isNotEmpty()) {
            Text("பணம் வந்தது: " + e.source)
        }
        if (e.note.isNotEmpty()) {
            Text("குறிப்பு: " + e.note)
        }
        if (e.lastRemind.isNotEmpty()) {
            Text("கடைசி நினைவூட்டல்: " + e.lastRemind)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { openDial(context, e.mobile) }, modifier = Modifier.weight(1f)) { Text("அழை") }
            if (e.kind == "GIVEN") {
                Button(
                    onClick = {
                        openSms(context, e.mobile, reminderText(e))
                        onUpdate(e.copy(lastRemind = todayStr()))
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("SMS") }
                Button(
                    onClick = {
                        openWhatsApp(context, e.mobile, reminderText(e))
                        onUpdate(e.copy(lastRemind = todayStr()))
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("WhatsApp") }
            }
        }
        Button(
            onClick = {
                val act = findActivity(context)
                if (act != null) printEntry(act, e)
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("PDF / பிரிண்ட்") }

        Spacer(Modifier.height(8.dp))
        Text("மாசவாரி கணக்கு", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        for (k in 0 until e.months) {
            val d = dueOf(e, k)
            val ds = if (d != null) fmtDate(d) else "-"
            val isPaid = e.paid.getOrNull(k) == '1'
            val late = !isPaid && d != null && daysTo(d) < 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = isPaid,
                    onCheckedChange = { checked ->
                        val chars = e.paid.toCharArray()
                        chars[k] = if (checked) '1' else '0'
                        onUpdate(e.copy(paid = String(chars)))
                    }
                )
                Text(
                    "" + (k + 1) + ".  " + ds + "  —  ₹" + e.installment,
                    color = if (late) Color(0xFFC62828) else Color.Unspecified
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        if (confirmDelete) {
            Text("நிச்சயமா நீக்கணுமா?", color = Color(0xFFC62828))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onDelete) { Text("ஆமா, நீக்கு") }
                OutlinedButton(onClick = { confirmDelete = false }) { Text("வேண்டாம்") }
            }
        } else {
            OutlinedButton(onClick = { confirmDelete = true }) { Text("நீக்கு") }
        }
    }
}

@Composable
fun EntryForm(kind: String, onSave: (LoanEntry) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var months by remember { mutableStateOf("") }
    var installment by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("சொந்த பணம்") }
    var error by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("கடன் " + kindLabel(kind), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            label = { Text("பேர்") }, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = mobile, onValueChange = { mobile = it },
            label = { Text("மொபைல் நம்பர்") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = amount, onValueChange = { amount = it.filter { c -> c.isDigit() } },
            label = { Text("தொகை (₹)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = months, onValueChange = { months = it.filter { c -> c.isDigit() } },
            label = { Text("எத்தனை மாசம்") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = installment, onValueChange = { installment = it.filter { c -> c.isDigit() } },
            label = { Text("மாசத் தவணை (₹)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = first, onValueChange = { first = it },
            label = { Text("முதல் தவணை தேதி (25/01/2027)") },
            modifier = Modifier.fillMaxWidth()
        )
        if (kind == "GIVEN") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = source == "சொந்த பணம்", onClick = { source = "சொந்த பணம்" })
                Text("சொந்த பணம்")
                Spacer(Modifier.width(12.dp))
                RadioButton(selected = source == "லோன் பணம்", onClick = { source = "லோன் பணம்" })
                Text("லோன் பணம்")
            }
        }
        OutlinedTextField(
            value = note, onValueChange = { note = it },
            label = { Text("குறிப்பு (விருப்பம்)") }, modifier = Modifier.fillMaxWidth()
        )
        if (error.isNotEmpty()) {
            Text(error, color = Color(0xFFC62828))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val amt = amount.toLongOrNull() ?: 0L
                val m = months.toIntOrNull() ?: 0
                val inst = installment.toLongOrNull() ?: 0L
                if (name.isBlank()) {
                    error = "பேர் போடுங்க"
                } else if (amt <= 0L) {
                    error = "தொகை போடுங்க"
                } else if (m < 1 || m > 120) {
                    error = "மாசங்கள் 1 முதல் 120 வரை போடுங்க"
                } else if (inst <= 0L) {
                    error = "மாசத் தவணை போடுங்க"
                } else if (parseDate(first) == null) {
                    error = "தேதியை 25/01/2027 மாதிரி போடுங்க"
                } else {
                    onSave(
                        LoanEntry(
                            System.currentTimeMillis(), kind, clean(name), clean(mobile),
                            amt, first.trim(), m, inst,
                            if (kind == "GIVEN") source else "",
                            "0".repeat(m), clean(note), ""
                        )
                    )
                }
            }) { Text("சேமி") }
            OutlinedButton(onClick = onCancel) { Text("ரத்து") }
        }
    }
}
