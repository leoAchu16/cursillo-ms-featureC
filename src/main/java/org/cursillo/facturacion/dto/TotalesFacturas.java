package org.cursillo.facturacion.dto;

/**
 * Resultado de la consulta que cuenta y suma facturas.
 */
public record TotalesFacturas(Long cantidad, Long total) {
}
