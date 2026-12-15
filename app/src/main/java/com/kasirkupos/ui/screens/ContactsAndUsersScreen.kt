package com.kasirkupos.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasirkupos.data.local.CustomerEntity
import com.kasirkupos.data.local.OperatorEntity
import com.kasirkupos.data.local.SupplierEntity
import com.kasirkupos.ui.components.EmptyStateView
import com.kasirkupos.ui.components.SectionHeader
import com.kasirkupos.ui.viewmodel.PosViewModel
import kotlinx.coroutines.launch

@Composable
fun DataCustomerScreen(viewModel: PosViewModel) {
    val customers by viewModel.customers.collectAsStateWithLifecycle()
    val priceLevels by viewModel.priceLevels.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<CustomerEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = null; showForm = true }) {
                Icon(Icons.Default.PersonAdd, contentDescription = "Tambah Customer")
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
            SectionHeader("Data Customer", "Pelanggan & level harga default")
            Spacer(Modifier.height(8.dp))
            if (customers.isEmpty()) {
                EmptyStateView(Icons.Default.People, "Belum Ada Customer", "Tambahkan pelanggan tetap Anda.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(customers, key = { it.id }) { cust ->
                        val lvl = priceLevels.firstOrNull { it.id == cust.priceLevelId }?.name ?: "Umum"
                        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(cust.name, fontWeight = FontWeight.Bold)
                                    Text("${cust.phone.ifBlank { "Tanpa No. HP" }} • Level: $lvl", style = MaterialTheme.typography.bodySmall)
                                    if (cust.address.isNotBlank()) Text(cust.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row {
                                    IconButton(onClick = { editing = cust; showForm = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
                                    if (cust.id > 1L) {
                                        IconButton(onClick = { scope.launch { viewModel.repo.deleteCustomer(cust) } }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        var name by remember(editing) { mutableStateOf(editing?.name ?: "") }
        var phone by remember(editing) { mutableStateOf(editing?.phone ?: "") }
        var address by remember(editing) { mutableStateOf(editing?.address ?: "") }
        var priceLevelId by remember(editing) { mutableStateOf(editing?.priceLevelId ?: 1L) }
        var notes by remember(editing) { mutableStateOf(editing?.notes ?: "") }

        AlertDialog(
            onDismissRequest = { showForm = false },
            title = { Text(if (editing == null) "Tambah Customer" else "Edit Customer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Pelanggan") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("No. HP / WhatsApp") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Alamat") }, modifier = Modifier.fillMaxWidth())
                    Text("Level Harga Default:", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        priceLevels.forEach { lvl ->
                            FilterChip(selected = priceLevelId == lvl.id, onClick = { priceLevelId = lvl.id }, label = { Text(lvl.name) })
                        }
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Catatan") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        scope.launch {
                            viewModel.repo.saveCustomer(CustomerEntity(id = editing?.id ?: 0L, name = name.trim(), phone = phone.trim(), address = address.trim(), priceLevelId = priceLevelId, notes = notes.trim()))
                        }
                        showForm = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showForm = false }) { Text("Batal") } }
        )
    }
}

@Composable
fun DataSupplierScreen(viewModel: PosViewModel) {
    val suppliers by viewModel.suppliers.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<SupplierEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = null; showForm = true }) {
                Icon(Icons.Default.AddBusiness, contentDescription = "Tambah Supplier")
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
            SectionHeader("Data Supplier", "Pemasok & distributor stok barang")
            Spacer(Modifier.height(8.dp))
            if (suppliers.isEmpty()) {
                EmptyStateView(Icons.Default.LocalShipping, "Belum Ada Supplier", "Tambahkan kontak pemasok barang Anda.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(suppliers, key = { it.id }) { sup ->
                        Card(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(sup.name, fontWeight = FontWeight.Bold)
                                    Text("${sup.company.ifBlank { "Supplier" }} • ${sup.phone.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
                                    if (sup.address.isNotBlank()) Text(sup.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row {
                                    IconButton(onClick = { editing = sup; showForm = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
                                    IconButton(onClick = { scope.launch { viewModel.repo.deleteSupplier(sup) } }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        var name by remember(editing) { mutableStateOf(editing?.name ?: "") }
        var company by remember(editing) { mutableStateOf(editing?.company ?: "") }
        var phone by remember(editing) { mutableStateOf(editing?.phone ?: "") }
        var address by remember(editing) { mutableStateOf(editing?.address ?: "") }
        var notes by remember(editing) { mutableStateOf(editing?.notes ?: "") }

        AlertDialog(
            onDismissRequest = { showForm = false },
            title = { Text(if (editing == null) "Tambah Supplier" else "Edit Supplier") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Kontak / Supplier") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text("Perusahaan / Agen") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("No. Telepon") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Alamat") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Catatan") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        scope.launch {
                            viewModel.repo.saveSupplier(SupplierEntity(id = editing?.id ?: 0L, name = name.trim(), phone = phone.trim(), address = address.trim(), company = company.trim(), notes = notes.trim()))
                        }
                        showForm = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showForm = false }) { Text("Batal") } }
        )
    }
}

@Composable
fun OperatorScreen(viewModel: PosViewModel) {
    val operators by viewModel.operators.collectAsStateWithLifecycle()
    val currentOp by viewModel.currentOperator.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<OperatorEntity?>(null) }
    var showForm by remember { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = null; showForm = true }) {
                Icon(Icons.Default.PersonAddAlt1, contentDescription = "Tambah Operator")
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
            SectionHeader("Manajemen User / Operator", "Kelola akun kasir, admin, dan pemilik toko")
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(operators, key = { it.id }) { op ->
                    val isCurrent = currentOp?.id == op.id
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(if (isCurrent) 2.dp else 1.dp, if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(op.name, fontWeight = FontWeight.Bold)
                                    if (isCurrent) {
                                        Badge { Text("Aktif") }
                                    }
                                }
                                Text("@${op.username} • Role: ${op.role}", style = MaterialTheme.typography.bodySmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = op.isActive,
                                    enabled = !isCurrent,
                                    onCheckedChange = { checked ->
                                        scope.launch { viewModel.repo.saveOperator(op.copy(isActive = checked)) }
                                    }
                                )
                                IconButton(onClick = { editing = op; showForm = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit") }
                                if (!isCurrent && op.id > 1L) {
                                    IconButton(onClick = { scope.launch { viewModel.repo.deleteOperator(op) } }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        var name by remember(editing) { mutableStateOf(editing?.name ?: "") }
        var username by remember(editing) { mutableStateOf(editing?.username ?: "") }
        var pin by remember(editing) { mutableStateOf(editing?.pin ?: "1234") }
        var role by remember(editing) { mutableStateOf(editing?.role ?: "KASIR") }

        AlertDialog(
            onDismissRequest = { showForm = false },
            title = { Text(if (editing == null) "Tambah Operator" else "Edit Operator") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Lengkap") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pin, onValueChange = { pin = it }, label = { Text("PIN / Password") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth())
                    Text("Peran / Role:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("OWNER", "ADMIN", "KASIR").forEach { r ->
                            FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank() && username.isNotBlank() && pin.isNotBlank()) {
                        scope.launch {
                            viewModel.repo.saveOperator(
                                OperatorEntity(
                                    id = editing?.id ?: 0L,
                                    name = name.trim(),
                                    username = username.trim(),
                                    pin = pin.trim(),
                                    role = role,
                                    isActive = editing?.isActive ?: true
                                )
                            )
                        }
                        showForm = false
                    }
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showForm = false }) { Text("Batal") } }
        )
    }
}
