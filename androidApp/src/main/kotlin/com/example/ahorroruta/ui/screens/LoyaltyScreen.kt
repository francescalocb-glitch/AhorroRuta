package com.example.ahorroruta.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.unit.dp
import com.ahorroruta.model.LoyaltyDiscount
import com.ahorroruta.model.Vehicle

@Composable
fun LoyaltyScreen(
    vehicle: Vehicle,
    onVehicleUpdated: (Vehicle) -> Unit
) {
    var newBrandSlug by remember { mutableStateOf("") }
    var newDiscountText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text("Descuentos de Fidelización por Marca", style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.height(8.dp))
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Añadir Descuento de Marca", style = MaterialTheme.typography.titleMedium)

                    OutlinedTextField(
                        value = newBrandSlug,
                        onValueChange = { newBrandSlug = it },
                        label = { Text("Slug de Marca (ej. repsol, galp, bp, shell, cepsa)") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = newDiscountText,
                        onValueChange = { newValue: String ->
                            newDiscountText = newValue.filter { it.isDigit() || it == '.' || it == ',' }
                        },
                        label = { Text("Descuento (€/L, ej. 0.36 o 0,36)") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            val discountVal = newDiscountText.replace(',', '.').toDoubleOrNull() ?: 0.0
                            if (newBrandSlug.isNotBlank() && discountVal > 0.0) {
                                val newRule = LoyaltyDiscount(
                                    brandSlug = newBrandSlug.trim().lowercase(),
                                    fuels = emptyList(),
                                    discountEurL = discountVal
                                )
                                val updatedList = vehicle.loyaltyDiscounts + newRule
                                onVehicleUpdated(vehicle.copy(loyaltyDiscounts = updatedList))
                                newBrandSlug = ""
                                newDiscountText = ""
                            }
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Guardar Descuento")
                    }
                }
            }
        }

        item {
            Text("Reglas de Descuento Activas", style = MaterialTheme.typography.titleLarge)
        }

        if (vehicle.loyaltyDiscounts.isEmpty()) {
            item {
                Text("No hay reglas de descuento configuradas.", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            items(vehicle.loyaltyDiscounts) { rule ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Marca: ${rule.brandSlug.uppercase()}", style = MaterialTheme.typography.titleMedium)
                            Text("Descuento: -${rule.discountEurL} €/L", style = MaterialTheme.typography.bodyMedium)
                        }

                        IconButton(
                            onClick = {
                                val filtered = vehicle.loyaltyDiscounts.filter { it != rule }
                                onVehicleUpdated(vehicle.copy(loyaltyDiscounts = filtered))
                            }
                        ) {
                            Text("❌")
                        }
                    }
                }
            }
        }
    }
}
