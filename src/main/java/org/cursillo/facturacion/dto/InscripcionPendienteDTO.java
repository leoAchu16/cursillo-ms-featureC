package org.cursillo.facturacion.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Inscripción pendiente de pago, con lo necesario para mostrar qué se va a facturar.
 * subtotal: suma de los costos de los detalles. total: lo que se cobra (con el descuento aplicado).
 */
public record InscripcionPendienteDTO(
        Integer idInscripcion,
        LocalDate fechaInscripcion,
        Integer subtotal,
        String nombreDescuento,
        Integer porcentajeDescuento,
        Integer total,
        List<String> conceptos,
        List<DetalleInscripcionPendienteDTO> detalles) {
}
