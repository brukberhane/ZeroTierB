package com.brukb.zerotier.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.brukb.zerotier.R
import com.brukb.zerotier.data.model.Moon
import com.brukb.zerotier.data.model.PlanetSource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RootsScreen(
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onImportFile: () -> Unit,
) {
    val ui by viewModel.uiState.collectAsState()
    val roots = ui.roots
    val pending by viewModel.pendingImport.collectAsState()
    val snack by viewModel.rootsSnack.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var worldId by remember { mutableStateOf("") }
    var seed by remember { mutableStateOf("") }
    var confirmDeleteCustom by remember { mutableStateOf(false) }
    val atCap = roots.moons.size >= Moon.MAX_MOONS

    LaunchedEffect(snack) {
        val message = snack ?: return@LaunchedEffect
        viewModel.clearRootsSnack()
        snackbarHostState.showSnackbar(message)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.roots_title)) },
        text = {
            Box {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(R.string.roots_moons_header),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    roots.moons.forEach { moon ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    moon.label.ifBlank { moon.worldId },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (moon.label.isNotBlank()) {
                                    Text(
                                        moon.worldId,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                            IconButton(onClick = { viewModel.removeMoon(moon.worldId) }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.roots_delete_moon),
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = worldId,
                        onValueChange = { worldId = it },
                        label = { Text(stringResource(R.string.roots_add_world_id)) },
                        singleLine = true,
                        enabled = !atCap,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = seed,
                        onValueChange = { seed = it },
                        label = { Text(stringResource(R.string.roots_add_seed)) },
                        singleLine = true,
                        enabled = !atCap,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        onClick = {
                            viewModel.addMoonById(worldId, seed)
                            worldId = ""
                            seed = ""
                        },
                        enabled = !atCap,
                    ) {
                        Text(stringResource(R.string.roots_add_moon))
                    }
                    TextButton(onClick = onImportFile) {
                        Text(stringResource(R.string.roots_import_file))
                    }

                    if (rootsLatchVisible(roots.moons.size)) {
                        RootsSwitchRow(
                            label = stringResource(R.string.roots_airgap_latch),
                            checked = roots.airgapWithoutMoons,
                            onCheckedChange = viewModel::setAirgapWithoutMoons,
                        )
                        Text(
                            stringResource(R.string.roots_airgap_latch_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (rootsAirgapSwitchVisible(roots.moons.size, roots.airgapWithoutMoons)) {
                        RootsSwitchRow(
                            label = stringResource(R.string.roots_airgap),
                            checked = roots.airgap,
                            onCheckedChange = viewModel::setAirgap,
                        )
                    }
                    if (roots.airgap) {
                        Text(
                            stringResource(R.string.roots_dummy_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (rootsPlanetControlVisible(roots.customPlanetPresent)) {
                        val planetEnabled = rootsPlanetControlEnabled(
                            roots.customPlanetPresent,
                            roots.airgap,
                        )
                        val sources = PlanetSource.entries
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            sources.forEachIndexed { index, source ->
                                SegmentedButton(
                                    selected = roots.planetSource == source,
                                    onClick = { viewModel.setPlanetSource(source) },
                                    enabled = planetEnabled,
                                    shape = SegmentedButtonDefaults.itemShape(index, sources.size),
                                ) {
                                    Text(
                                        stringResource(
                                            if (source == PlanetSource.EARTH) {
                                                R.string.roots_planet_earth
                                            } else {
                                                R.string.roots_planet_custom
                                            },
                                        ),
                                    )
                                }
                            }
                        }
                        TextButton(onClick = { confirmDeleteCustom = true }) {
                            Text(stringResource(R.string.roots_delete_custom))
                        }
                    }
                }
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )

    pending?.let { import ->
        AlertDialog(
            onDismissRequest = viewModel::cancelPendingImport,
            title = { Text(stringResource(pendingConfirmRes(import), import.worldId)) },
            confirmButton = {
                TextButton(onClick = viewModel::confirmPendingImport) {
                    Text(stringResource(R.string.add))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelPendingImport) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (confirmDeleteCustom) {
        AlertDialog(
            onDismissRequest = { confirmDeleteCustom = false },
            title = { Text(stringResource(R.string.roots_delete_custom)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteCustom = false
                    viewModel.deleteCustomPlanet()
                }) {
                    Text(stringResource(R.string.roots_delete_custom))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteCustom = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

private fun pendingConfirmRes(pending: PendingRootsImport): Int = when (pending) {
    is PendingRootsImport.MoonBinary -> R.string.roots_confirm_orbit
    is PendingRootsImport.MoonJson -> R.string.roots_confirm_moon_json
    is PendingRootsImport.Planet -> R.string.roots_confirm_planet
}

@Composable
private fun RootsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
