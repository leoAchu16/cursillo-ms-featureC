package org.cursillo.facturacion.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.cursillo.commons.dto.FacturaDTO;
import org.cursillo.commons.entities.Enums.MetodoPago;
import org.cursillo.facturacion.dto.ResumenMesDTO;
import org.cursillo.facturacion.exception.ResourceNotFoundException;
import org.cursillo.facturacion.security.UsuarioActual;
import org.cursillo.facturacion.service.FacturaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/facturas")
@Tag(name = "Facturas", description = "Facturas emitidas a alumnos, con sus detalles anidados")
@ApiResponse(responseCode = "401", description = "Token ausente, inválido o expirado")
@ApiResponse(responseCode = "403", description = "El rol no tiene permiso para esta acción")
public class FacturaController {

    private static final Logger log = LoggerFactory.getLogger(FacturaController.class);

    private final FacturaService service;
    private final UsuarioActual usuarioActual;

    public FacturaController(FacturaService service, UsuarioActual usuarioActual) {
        this.service = service;
        this.usuarioActual = usuarioActual;
    }

    @Operation(summary = "Crear una factura con sus detalles",
            description = "Cobra una inscripción pendiente (idInscripcion), otros conceptos (detallesFactura) o ambos. "
                    + "El total, las líneas de la inscripción y la secretaria los define el backend.")
    @ApiResponse(responseCode = "201", description = "Factura creada")
    @ApiResponse(responseCode = "400", description = "Datos inválidos, inscripción ya pagada o no hay nada que cobrar")
    @PostMapping
    @PreAuthorize("hasRole('SECRETARIA')")
    public ResponseEntity<FacturaDTO> create(@RequestBody FacturaDTO dto) {
        log.info("POST /facturas - creando factura para alumno id={}", dto.getIdAlumno());
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(dto));
    }

    @Operation(summary = "Actualizar una factura",
            description = "Actualiza RUC, método de pago y fecha. No modifica el total ni los detalles.")
    @ApiResponse(responseCode = "200", description = "Factura actualizada")
    @ApiResponse(responseCode = "404", description = "Factura no encontrada")
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('SECRETARIA')")
    public ResponseEntity<FacturaDTO> update(@PathVariable Integer id, @RequestBody FacturaDTO dto) {
        log.info("PUT /facturas/{} - actualizando factura", id);
        return ResponseEntity.ok(service.update(id, dto));
    }

    @Operation(summary = "Obtener una factura por id")
    @ApiResponse(responseCode = "200", description = "Factura encontrada")
    @ApiResponse(responseCode = "404", description = "Factura no encontrada o inactiva")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ALUMNO', 'SECRETARIA')")
    public ResponseEntity<FacturaDTO> getById(@PathVariable Integer id) {
        log.info("GET /facturas/{}", id);
        FacturaDTO factura = service.getById(id);
        // El chequeo va acá y no en el service porque getById está cacheado (@Cacheable):
        // la caché es compartida entre usuarios. Se responde 404 para no revelar que existe.
        if (usuarioActual.esSoloAlumno() && !usuarioActual.esDuenho(factura.getIdAlumno())) {
            throw new ResourceNotFoundException("Factura no encontrada: " + id);
        }
        return ResponseEntity.ok(factura);
    }

    @Operation(summary = "Listar facturas activas (paginado)")
    @ApiResponse(responseCode = "200", description = "Página de facturas")
    @GetMapping
    @PreAuthorize("hasAnyRole('ALUMNO', 'SECRETARIA')")
    public ResponseEntity<Page<FacturaDTO>> getAll(@ParameterObject Pageable pageable) {
        log.info("GET /facturas - page={}, size={}", pageable.getPageNumber(), pageable.getPageSize());
        return ResponseEntity.ok(service.getAll(pageable));
    }

    @Operation(summary = "Buscar facturas por texto y método de pago (paginado)",
            description = "El texto q busca en el nombre del alumno, RUC, número de factura, "
                    + "fecha (dd/mm/aaaa o aaaa-mm-dd) y total. El método de pago es opcional.")
    @ApiResponse(responseCode = "200", description = "Página de facturas que coinciden con los filtros")
    @GetMapping("/search")
    @PreAuthorize("hasAnyRole('ALUMNO', 'SECRETARIA')")
    public ResponseEntity<Page<FacturaDTO>> search(
            @Parameter(description = "Texto a buscar: alumno, RUC, N° de factura, fecha o total (opcional)")
            @RequestParam(required = false) String q,
            @Parameter(description = "Método de pago exacto (opcional)")
            @RequestParam(required = false) MetodoPago metodoPago,
            @ParameterObject Pageable pageable) {
        log.info("GET /facturas/search - q={}, metodoPago={}", q, metodoPago);
        return ResponseEntity.ok(service.search(q, metodoPago, pageable));
    }

    @Operation(summary = "Resumen de lo facturado en el mes actual",
            description = "Cantidad de facturas activas emitidas en el mes y suma de sus totales.")
    @ApiResponse(responseCode = "200", description = "Resumen del mes")
    @GetMapping("/resumen-mes")
    @PreAuthorize("hasRole('SECRETARIA')")
    public ResponseEntity<ResumenMesDTO> resumenDelMes() {
        log.info("GET /facturas/resumen-mes");
        return ResponseEntity.ok(service.resumenDelMes());
    }

    @Operation(summary = "Eliminar una factura (borrado lógico)")
    @ApiResponse(responseCode = "204", description = "Factura marcada como inactiva")
    @ApiResponse(responseCode = "404", description = "Factura no encontrada")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('SECRETARIA')")
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        log.info("DELETE /facturas/{}", id);
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
