package com.example.ahorroruta.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ahorroruta.model.FuelType
import com.ahorroruta.model.Vehicle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GarageScreen(
    activeVehicle: Vehicle,
    savedVehicles: List<Vehicle>,
    onSelectActiveVehicle: (Vehicle) -> Unit,
    onSaveVehicle: (Vehicle) -> Unit,
    onDeleteVehicle: (Vehicle) -> Unit
) {
    var nameText by remember(activeVehicle) { mutableStateOf(activeVehicle.name) }
    var plateText by remember(activeVehicle) { mutableStateOf(activeVehicle.licensePlate) }
    var selectedFuel by remember(activeVehicle) { mutableStateOf(activeVehicle.fuel) }
    var maxRangeText by remember(activeVehicle) { mutableStateOf(activeVehicle.maxRangeKm.toString()) }
    var reserveText by remember(activeVehicle) { mutableStateOf(activeVehicle.reserveKm.toString()) }

    var expandedFuel by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("🚘 Dashboard Garaje", style = MaterialTheme.typography.headlineMedium)
        }

        // Form for Creating / Editing Active Vehicle Configuration
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Configuración de Vehículo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    // Nombre de la Configuración
                    OutlinedTextField(
                        value = nameText,
                        onValueChange = { newValue: String -> nameText = newValue },
                        label = { Text("Nombre de la Configuración") },
                        placeholder = { Text("Introduce un nombre") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Matrícula: Alfanumérico con letras en mayúsculas
                    OutlinedTextField(
                        value = plateText,
                        onValueChange = { newValue: String ->
                            plateText = newValue.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.uppercase()
                        },
                        label = { Text("Matrícula") },
                        placeholder = { Text("Matrícula del vehículo") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            capitalization = KeyboardCapitalization.Characters
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Tipo de Combustible (API preciosgasolina)", style = MaterialTheme.typography.labelLarge)

                    // Clickable Box Overlay Dropdown for 100% reliable fuel selection
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = selectedFuel.displayName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Selecciona Carburante") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedFuel) },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable { expandedFuel = true }
                        )

                        DropdownMenu(
                            expanded = expandedFuel,
                            onDismissRequest = { expandedFuel = false }
                        ) {
                            FuelType.entries.forEach { fuel ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            fuel.displayName,
                                            fontWeight = if (fuel == selectedFuel) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        selectedFuel = fuel
                                        expandedFuel = false
                                        val updated = activeVehicle.copy(
                                            name = nameText.ifBlank { "Mi Vehículo" },
                                            licensePlate = plateText.trim().uppercase(),
                                            fuel = fuel,
                                            maxRangeKm = maxRangeText.replace(',', '.').toDoubleOrNull() ?: 600.0,
                                            reserveKm = reserveText.replace(',', '.').toDoubleOrNull() ?: 50.0
                                        )
                                        onSaveVehicle(updated)
                                    }
                                )
                            }
                        }
                    }

                    // Autonomía Máxima: Numérico
                    OutlinedTextField(
                        value = maxRangeText,
                        onValueChange = { newValue: String ->
                            maxRangeText = newValue.filter { it.isDigit() || it == '.' || it == ',' }
                        },
                        label = { Text("Autonomía Máxima (km)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Margen de Reserva: Numérico
                    OutlinedTextField(
                        value = reserveText,
                        onValueChange = { newValue: String ->
                            reserveText = newValue.filter { it.isDigit() || it == '.' || it == ',' }
                        },
                        label = { Text("Margen de Reserva de Seguridad (km)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            val maxRange = maxRangeText.replace(',', '.').toDoubleOrNull() ?: 600.0
                            val reserve = reserveText.replace(',', '.').toDoubleOrNull() ?: 50.0
                            val updatedVehicle = activeVehicle.copy(
                                name = nameText.ifBlank { "Mi Vehículo" },
                                licensePlate = plateText.trim().uppercase(),
                                fuel = selectedFuel,
                                maxRangeKm = maxRange,
                                reserveKm = reserve
                            )
                            onSaveVehicle(updatedVehicle)
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("💾 Guardar Configuración")
                    }
                }
            }
        }

        // List of Saved Vehicles in the Garage
        item {
            Text("Vehículos Guardados en Garaje", style = MaterialTheme.typography.titleLarge)
        }

        if (savedVehicles.isEmpty()) {
            item {
                Text("No hay vehículos guardados todavía.", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            items(savedVehicles) { vehicleItem: Vehicle ->
                val isActive = vehicleItem.id == activeVehicle.id
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "🚘 ${vehicleItem.name}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (vehicleItem.licensePlate.isNotBlank()) {
                                Text(
                                    "Matrícula: ${vehicleItem.licensePlate}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Text(
                                "Combustible: ${vehicleItem.fuel.displayName} | Autonomía: ${vehicleItem.maxRangeKm.toInt()} km (Reserva: ${vehicleItem.reserveKm.toInt()} km)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isActive) {
                                Text("🟢 Activo", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            } else {
                                Button(onClick = { onSelectActiveVehicle(vehicleItem) }) {
                                    Text("Activar")
                                }
                            }

                            IconButton(onClick = { onDeleteVehicle(vehicleItem) }) {
                                Text("❌")
                            }
                        }
                    }
                }
            }
        }
    }
}
