package org.cursillo.facturacion.service;

import org.cursillo.commons.entities.Enums.EstadoPago;
import org.cursillo.commons.entities.Inscripciones.DetallesInscripcion;
import org.cursillo.commons.entities.Inscripciones.Inscripcion;
import org.cursillo.commons.entities.descuentos.Descuento;
import org.cursillo.facturacion.dto.AlumnoResumenDTO;
import org.cursillo.facturacion.dto.DetalleInscripcionPendienteDTO;
import org.cursillo.facturacion.dto.InscripcionPendienteDTO;
import org.cursillo.facturacion.repository.AlumnoRepository;
import org.cursillo.facturacion.repository.InscripcionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Datos de solo lectura que necesita el formulario de factura:
 * lista de alumnos por nombre e inscripciones pendientes de pago de un alumno.
 */
@Service
public class OpcionesFacturacionService {

    private static final int MAX_ALUMNOS = 200;

    private final AlumnoRepository alumnoRepository;
    private final InscripcionRepository inscripcionRepository;

    public OpcionesFacturacionService(AlumnoRepository alumnoRepository,
                                      InscripcionRepository inscripcionRepository) {
        this.alumnoRepository = alumnoRepository;
        this.inscripcionRepository = inscripcionRepository;
    }

    @Transactional(readOnly = true)
    public List<AlumnoResumenDTO> listarAlumnos(String q) {
        String texto = q == null ? "" : q.trim();
        return alumnoRepository.buscarActivos(texto, PageRequest.of(0, MAX_ALUMNOS)).stream()
                .map(a -> new AlumnoResumenDTO(a.getIdUsuario(), a.getNombre()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InscripcionPendienteDTO> listarInscripcionesPendientes(Integer idAlumno) {
        return inscripcionRepository.findByAlumnoYEstado(idAlumno, EstadoPago.PENDIENTE).stream()
                .map(this::toPendiente)
                .toList();
    }

    private InscripcionPendienteDTO toPendiente(Inscripcion i) {
        Descuento descuento = i.getDescuento();
        return new InscripcionPendienteDTO(
                i.getIdInscripcion(),
                i.getFechaInscripcion(),
                i.getDetalles().stream().mapToInt(DetallesInscripcion::getCosto).sum(),
                descuento != null ? descuento.getNombre() : null,
                descuento != null ? descuento.getPorcentaje() : null,
                i.getTotal(),
                i.getDetalles().stream().map(DetallesInscripcion::getConceptoDescripcion).toList(),
                i.getDetalles().stream()
                        .map(d -> new DetalleInscripcionPendienteDTO(d.getConceptoDescripcion(), d.getCosto()))
                        .toList());
    }
}
