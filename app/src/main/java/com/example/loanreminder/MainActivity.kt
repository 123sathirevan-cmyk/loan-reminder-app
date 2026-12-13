package com.example.loanreminder

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class Loan(
    val id: Long,
    val name: String,
    val mobile: String,
    val amount: String,
    val due: String,
    val source: String,
    val paid: Boolean
)

fun clean(s: String): String = s.replace("|", " ").replace("\n", " ").trim()

fun saveLoans(context: Context, list: List<Loan>) {
    val text = list.joinToString("\n") {
        listOf(it.id, it.name, it.mobile, it.amount, it.due, it.source, it.paid).joinToString("|")
    }
    context.getSharedPreferences("loans", Context.MODE_PRIVATE)
        .edit().putString("data", text).apply()
}

fun loadLoans(context: Context): List<Loan> {
    val text = context.getSharedPreferences("loans", Context.MODE_PRIVATE)
        .getString("data", "") ?: ""
    return text.split("\n").mapNotNull { line ->
        val p = line.split("|")
        if (p.size < 7) null
        else Loan(p[0].toLongOrNull() ?: 0L, p[1], p[2], p[3], p[4], p[5], p[6] == "true")
    }
}

fun daysLeft(due: String): Int? {
    return try {
        val f = SimpleDateFormat("dd/MM/yyyy", Locale.US)
        f.isLenient = false
        val d = f.parse(due) ?: return null
        val today = f.parse(f.format(Date())) ?: return null
        TimeUnit.MILLISECONDS.toDays(d.time - today.time).toInt()
    } catch (e: Exception) {
        null
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    LoanApp()
                }
            }
        }
    }
}

@Composable
fun LoanApp() {
    val context = LocalContext.current
    var loans by remember { mutableStateOf(loadLoans(context)) }
    var showForm by remember { mutableStateOf(false) }

    fun update(newList: List<Loan>) {
        loans = newList
        saveLoans(context, newList)
    }

    if (showForm) {
        AddLoanForm(
            onSave = { loan ->
                update(loans + loan)
                showForm = false
            },
            onCancel = { showForm = false }
        )
    } else {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text("கடன் ரிமைண்டர்", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { showForm = true }, modifier = Modifier.fillMaxWidth()) {
                Text("+ புதிய கடன் சேர்")
            }
            Spacer(Modifier.height(8.dp))
            val total = loans.filter { !it.paid }.sumOf { it.amount.toLongOrNull() ?: 0L }
            Text("வர வேண்டிய மொத்தம்: ₹$total", fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            val sorted = loans.sortedWith(
                compareBy({ it.paid }, { daysLeft(it.due) ?: Int.MAX_VALUE })
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sorted, key = { it.id }) { loan ->
                    LoanCard(
                        loan = loan,
                        onTogglePaid = {
                            update(loans.map { if (it.id == loan.id) it.copy(paid = !it.paid) else it })
                        },
                        onDelete = {
                            update(loans.filter { it.id != loan.id })
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun LoanCard(loan: Loan, onTogglePaid: () -> Unit, onDelete: () -> Unit) {
    val left = daysLeft(loan.due)
    val status = when {
        loan.paid -> "திரும்ப கிடைச்சுது ✓"
        left == null -> "தேதி தவறு"
        left < 0 -> "${-left} நாள் தாமதம்"
        left == 0 -> "இன்னிக்கு!"
        else -> "$left நாள் இருக்கு"
    }
    val color = when {
        loan.paid -> Color(0xFF2E7D32)
        left != null && left <= 0 -> Color(0xFFC62828)
        left != null && left <= 3 -> Color(0xFFEF6C00)
        else -> Color.Unspecified
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(loan.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("மொபைல்: ${loan.mobile}")
            Text("தொகை: ₹${loan.amount} (${loan.source})")
            Text("தேதி: ${loan.due}")
            Text(status, color = color, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onTogglePaid) {
                    Text(if (loan.paid) "மறுபடி நிலுவை" else "கிடைச்சுது")
                }
                OutlinedButton(onClick = onDelete) { Text("நீக்கு") }
            }
        }
    }
}

@Composable
fun AddLoanForm(onSave: (Loan) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("சொந்த பணம்") }
    var error by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("புதிய கடன்", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("பேர்") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = mobile,
            onValueChange = { mobile = it },
            label = { Text("மொபைல் நம்பர்") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = amount,
            onValueChange = { amount = it.filter { c -> c.isDigit() } },
            label = { Text("தொகை (₹)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = due,
            onValueChange = { due = it },
            label = { Text("திருப்பி தர வேண்டிய தேதி (25/12/2026)") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = source == "சொந்த பணம்",
                onClick = { source = "சொந்த பணம்" }
            )
            Text("சொந்த பணம்")
            Spacer(Modifier.width(12.dp))
            RadioButton(
                selected = source == "லோன் பணம்",
                onClick = { source = "லோன் பணம்" }
            )
            Text("லோன் பணம்")
        }
        if (error.isNotEmpty()) {
            Text(error, color = Color(0xFFC62828))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (name.isBlank()) {
                    error = "பேர் போடுங்க"
                } else if (daysLeft(due.trim()) == null) {
                    error = "தேதியை 25/12/2026 மாதிரி போடுங்க"
                } else {
                    onSave(
                        Loan(
                            System.currentTimeMillis(),
                            clean(name),
                            clean(mobile),
                            amount,
                            due.trim(),
                            source,
                            false
                        )
                    )
                }
            }) { Text("சேமி") }
            OutlinedButton(onClick = onCancel) { Text("ரத்து") }
        }
    }
}
