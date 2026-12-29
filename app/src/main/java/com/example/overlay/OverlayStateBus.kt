package com.example.overlay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Estado global del escudo flotante ANTHI y del motor de servicio.
 * Regla estricta: todos los cambios de expansión/colapso y activo/pausa
 * ocurren ÚNICAMENTE por acción manual del conductor.
 */
data class OverlayRuntimeState(
    val isOverlayServiceRunning: Boolean = false,
    /** true = verde (ACTIVO), false = ámbar/naranja (PAUSADO) */
    val isEngineActive: Boolean = false,
    /** true = pausado automáticamente tras aceptar un viaje (se reactiva al volver a la sábana) */
    val isAutoPaused: Boolean = false,
    /** true = barra/panel desplegado, false = escudito compacto ANTHI */
    val isPanelExpanded: Boolean = false,
    /** true = omitir tarjetas Pon Tu Precio y evaluar solo Express */
    val onlyExpressEnabled: Boolean = false,
    /** true = caza rápida Solo Aeropuerto sin bloqueo por monto (techo 3,5 km o 4 km opcional) */
    val onlyAirportModeEnabled: Boolean = false,
    /** true = extender techo de Solo Aeropuerto hasta 4 km (apagado por defecto) */
    val airportExtended4kmEnabled: Boolean = false,
    val lastStatusNote: String = "Escudo listo en espera",
    val isForeignScreenDetected: Boolean = false,
    val isAccessibilityConnected: Boolean = false,
    val lastMatchedPackage: String = "Sin eventos aún"
)

object OverlayStateBus {
    private val _state = MutableStateFlow(OverlayRuntimeState())
    val state: StateFlow<OverlayRuntimeState> = _state.asStateFlow()

    fun setOverlayServiceRunning(running: Boolean) {
        _state.update {
            it.copy(
                isOverlayServiceRunning = running,
                // Al encender el overlay, inicia colapsado como escudito compacto
                isPanelExpanded = if (!running) false else it.isPanelExpanded
            )
        }
    }

    /** Acción manual exclusiva del botón Activar / Pausar */
    fun toggleEngineActive() {
        _state.update {
            val next = !it.isEngineActive
            it.copy(
                isEngineActive = next,
                isAutoPaused = false,
                lastStatusNote = if (next) "ACTIVO — leyendo solicitudes" else "PAUSADO / OCUPADO"
            )
        }
    }

    fun setEngineActive(active: Boolean) {
        _state.update {
            it.copy(
                isEngineActive = active,
                isAutoPaused = false,
                lastStatusNote = if (active) "ACTIVO — leyendo solicitudes" else "PAUSADO / OCUPADO"
            )
        }
    }

    /** Auto-pausa inteligente tras aceptar un viaje (detiene escaneo y refresco hasta volver a ofertas). */
    fun enterAutoPause(note: String = "Pausa auto — viaje tomado") {
        _state.update {
            it.copy(
                isEngineActive = false,
                isAutoPaused = true,
                lastStatusNote = note
            )
        }
    }

    /** Reactiva el escaneo únicamente si estaba en auto-pausa (nunca pisa una pausa manual). */
    fun resumeFromAutoPause(note: String = "Sábana detectada — escaneo reactivado") {
        _state.update {
            if (!it.isAutoPaused) return@update it
            it.copy(
                isEngineActive = true,
                isAutoPaused = false,
                lastStatusNote = note
            )
        }
    }

    /** Acción manual exclusiva: toque corto en el escudo o botón Guardar/Minimizar */
    fun setPanelExpanded(expanded: Boolean) {
        _state.update { it.copy(isPanelExpanded = expanded) }
    }

    fun togglePanelExpanded() {
        _state.update { it.copy(isPanelExpanded = !it.isPanelExpanded) }
    }

    /** Acción rápida manual: solo cambia el filtro Solo Express (no minimiza ni apaga el servicio) */
    fun toggleOnlyExpress() {
        _state.update {
            val next = !it.onlyExpressEnabled
            it.copy(
                onlyExpressEnabled = next,
                lastStatusNote = if (next) "Solo Express activo (omite Pon Tu Precio)" else "Solo Express desactivado"
            )
        }
    }

    fun setOnlyExpressEnabled(enabled: Boolean) {
        _state.update { it.copy(onlyExpressEnabled = enabled) }
    }

    fun setAirportMode(enabled: Boolean, extended4km: Boolean) {
        _state.update {
            if (it.onlyAirportModeEnabled == enabled && it.airportExtended4kmEnabled == extended4km) {
                return@update it
            }
            it.copy(
                onlyAirportModeEnabled = enabled,
                airportExtended4kmEnabled = extended4km,
                lastStatusNote = if (enabled) {
                    val cap = if (extended4km) "4 km" else "3,5 km"
                    "Solo Aeropuerto activo (tope $cap · sin bloqueo monto)"
                } else {
                    "Modo normal activo (tope 2 km · $2.500/km)"
                }
            )
        }
    }

    /** Acción rápida manual: alterna Solo Aeropuerto desde la burbuja sin cerrar ni reiniciar servicios */
    fun toggleOnlyAirportMode() {
        _state.update {
            val next = !it.onlyAirportModeEnabled
            val cap = if (it.airportExtended4kmEnabled) "4 km" else "3,5 km"
            it.copy(
                onlyAirportModeEnabled = next,
                lastStatusNote = if (next) {
                    "Solo Aeropuerto activo (tope $cap · sin bloqueo monto)"
                } else {
                    "Modo normal activo (tope 2 km · $2.500/km)"
                }
            )
        }
    }

    fun updateAccessibilityStatus(connected: Boolean, note: String? = null) {
        _state.update {
            it.copy(
                isAccessibilityConnected = connected,
                lastStatusNote = note ?: it.lastStatusNote
            )
        }
    }

    fun updateDidiTelemetry(
        packageName: String,
        foreignScreen: Boolean,
        note: String
    ) {
        _state.update {
            it.copy(
                lastMatchedPackage = packageName,
                isForeignScreenDetected = foreignScreen,
                lastStatusNote = note
            )
        }
    }
}
