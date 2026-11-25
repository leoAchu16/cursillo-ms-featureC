package org.cursillo.facturacion.dto;

/**
 * Lo facturado en un mes ("2026-11"): cantidad de facturas activas y suma de sus totales.
 */
public record ResumenMesDTO(String mes, long cantidad, long total) {
}
