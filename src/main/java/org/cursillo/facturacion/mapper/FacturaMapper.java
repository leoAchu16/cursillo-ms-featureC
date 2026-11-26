// FacturaMapper.java
package org.cursillo.facturacion.mapper;

import org.cursillo.commons.dto.FacturaDTO;
import org.cursillo.commons.dto.DetallesFacturaDTO;
import org.cursillo.commons.entities.Factura.Factura;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

@Component
public class FacturaMapper {

    private final DetallesFacturaMapper detallesFacturaMapper;

    public FacturaMapper(DetallesFacturaMapper detallesFacturaMapper) {
        this.detallesFacturaMapper = detallesFacturaMapper;
    }

    public FacturaDTO toDTO(Factura entity) {
        if (entity == null) return null;

        FacturaDTO dto = new FacturaDTO();
        dto.setIdFactura(entity.getIdFactura());
        dto.setIdAlumno(entity.getAlumno().getIdUsuario());
        dto.setNombreAlumno(entity.getAlumno().getNombre());
        dto.setIdSecretaria(entity.getSecretaria().getIdUsuario());
        dto.setNombreSecretaria(entity.getSecretaria().getNombre());
        dto.setIdInscripcion(entity.getInscripcion() != null ? entity.getInscripcion().getIdInscripcion() : null);
        dto.setRuc(entity.getRuc());
        dto.setTotal(entity.getTotal());
        dto.setMetodoPago(org.cursillo.commons.dto.MetodoPago.valueOf(entity.getMetodoPago().name()));
        dto.setFechaEmision(entity.getFechaEmision());

        // Descuento de la inscripción cobrada. No cambia: una inscripción pagada no admite otro descuento
        if (entity.getInscripcion() != null && entity.getInscripcion().getDescuento() != null) {
            dto.setNombreDescuento(entity.getInscripcion().getDescuento().getNombre());
            dto.setPorcentajeDescuento(entity.getInscripcion().getDescuento().getPorcentaje());
        }

        if (entity.getDetalles() != null) {
            List<DetallesFacturaDTO> detallesDTO = entity.getDetalles().stream()
                    .map(detallesFacturaMapper::toDTO)
                    .collect(Collectors.toList());
            dto.setDetallesFactura(detallesDTO);
        }
        return dto;
    }
}
