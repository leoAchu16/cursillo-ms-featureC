package org.cursillo.facturacion.service;

import org.cursillo.commons.dto.FacturaDTO;
import org.cursillo.commons.dto.DetallesFacturaDTO;
import org.cursillo.commons.entities.Conceptos.Concepto;
import org.cursillo.commons.entities.Enums.EstadoPago;
import org.cursillo.commons.entities.Enums.MetodoPago;
import org.cursillo.commons.entities.Factura.DetallesFactura;
import org.cursillo.commons.entities.Factura.Factura;
import org.cursillo.commons.entities.Inscripciones.DetalleExamen;
import org.cursillo.commons.entities.Inscripciones.DetallesInscripcion;
import org.cursillo.commons.entities.Inscripciones.Inscripcion;
import org.cursillo.commons.entities.Usuarios.Alumno;
import org.cursillo.commons.entities.Usuarios.Secretaria;
import org.cursillo.facturacion.dto.ResumenMesDTO;
import org.cursillo.facturacion.dto.TotalesFacturas;
import org.cursillo.facturacion.exception.ResourceNotFoundException;
import org.cursillo.facturacion.mapper.FacturaMapper;
import org.cursillo.facturacion.repository.AlumnoRepository;
import org.cursillo.facturacion.repository.ConceptoRepository;
import org.cursillo.facturacion.repository.FacturaRepository;
import org.cursillo.facturacion.repository.DetallesFacturaRepository;
import org.cursillo.facturacion.repository.InscripcionRepository;
import org.cursillo.facturacion.repository.SecretariaRepository;
import org.cursillo.facturacion.security.UsuarioActual;
import org.springframework.cache.annotation.CacheEvict; // Agregado
import org.springframework.cache.annotation.CachePut;   // Agregado
import org.springframework.cache.annotation.Cacheable; // Agregado
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class FacturaService {

    private static final int LARGO_MAXIMO_RUC = 10;
    private static final ZoneId ZONA = ZoneId.of("America/Asuncion");

    private final FacturaRepository facturaRepository;
    private final DetallesFacturaRepository detallesFacturaRepository;
    private final FacturaMapper facturaMapper;
    private final InscripcionRepository inscripcionRepository;
    private final ConceptoRepository conceptoRepository;
    private final AlumnoRepository alumnoRepository;
    private final SecretariaRepository secretariaRepository;
    private final UsuarioActual usuarioActual;

    public FacturaService(FacturaRepository facturaRepository,
                          DetallesFacturaRepository detallesFacturaRepository,
                          FacturaMapper facturaMapper,
                          InscripcionRepository inscripcionRepository,
                          ConceptoRepository conceptoRepository,
                          AlumnoRepository alumnoRepository,
                          SecretariaRepository secretariaRepository,
                          UsuarioActual usuarioActual) {
        this.facturaRepository = facturaRepository;
        this.detallesFacturaRepository = detallesFacturaRepository;
        this.facturaMapper = facturaMapper;
        this.inscripcionRepository = inscripcionRepository;
        this.conceptoRepository = conceptoRepository;
        this.alumnoRepository = alumnoRepository;
        this.secretariaRepository = secretariaRepository;
        this.usuarioActual = usuarioActual;
    }

    /**
     * Emite una factura que cobra una inscripción pendiente, otros conceptos, o ambas cosas.
     * Las líneas de la inscripción, el total y la secretaria los define el backend: del DTO solo se
     * toman el alumno, la inscripción, los otros conceptos con su cantidad, el RUC, el método y la fecha.
     * Transaccional: si algo falla, no queda la factura guardada a medias ni la inscripcion modificada.
     */
    @Transactional
    @CachePut(value = "facturas", key = "#result.idFactura")
    public FacturaDTO create(FacturaDTO dto) {
        // Se valida todo antes de guardar nada
        String ruc = validarRuc(dto.getRuc());
        MetodoPago metodoPago = validarMetodoPago(dto);
        LocalDate fechaEmision = validarFecha(dto.getFechaEmision() != null ? dto.getFechaEmision() : hoy());
        Secretaria secretaria = secretariaLogueada();
        Alumno alumno = buscarAlumno(dto.getIdAlumno());
        Inscripcion inscripcion = buscarInscripcion(dto.getIdInscripcion(), alumno);

        List<DetallesFactura> detalles = new ArrayList<>();
        long total = 0;

        // El total de la inscripción ya tiene aplicado su descuento
        if (inscripcion != null) {
            detalles.addAll(lineasDeInscripcion(inscripcion));
            total += inscripcion.getTotal();
        }
        for (DetallesFactura linea : lineasDeOtrosConceptos(dto.getDetallesFactura())) {
            detalles.add(linea);
            total += linea.getSubtotal();
        }
        if (detalles.isEmpty()) {
            throw new IllegalArgumentException("La factura debe cobrar una inscripción o al menos un concepto");
        }

        Factura factura = new Factura();
        factura.setAlumno(alumno);
        factura.setSecretaria(secretaria);
        factura.setInscripcion(inscripcion);
        factura.setRuc(ruc);
        factura.setMetodoPago(metodoPago);
        factura.setFechaEmision(fechaEmision);
        factura.setTotal(aEntero(total));
        Factura guardada = facturaRepository.save(factura);

        detalles.forEach(detalle -> detalle.setFactura(guardada));
        guardada.setDetalles(detallesFacturaRepository.saveAll(detalles));

        // La inscripción queda pagada y registra qué secretaria la cobró
        if (inscripcion != null) {
            inscripcion.setEstadoPago(EstadoPago.PAGADO);
            inscripcion.setSecretaria(secretaria);
            inscripcionRepository.save(inscripcion);
        }

        return facturaMapper.toDTO(guardada);
    }

    /**
     * Actualiza RUC, método de pago y fecha. El total y las líneas no cambian: dependen de lo que se cobró.
     * Actualiza la factura en la memoria caché cuando se edita.
     */
    @Transactional
    @CachePut(value = "facturas", key = "#id")
    public FacturaDTO update(Integer id, FacturaDTO dto) {
        Factura existente = facturaRepository.findByIdFacturaAndActivoTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("Factura no encontrada: " + id));

        existente.setRuc(validarRuc(dto.getRuc()));
        existente.setMetodoPago(validarMetodoPago(dto));
        if (dto.getFechaEmision() != null) {
            existente.setFechaEmision(validarFecha(dto.getFechaEmision()));
        }

        return facturaMapper.toDTO(facturaRepository.save(existente));
    }

    // Busca primero en Redis (clave facturas::<id>). Si no existe, consulta la base de datos y la guarda en caché
    @Cacheable(value = "facturas", key = "#id")
    public FacturaDTO getById(Integer id) {
        Factura entity = facturaRepository.findByIdFacturaAndActivoTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("Factura no encontrada: " + id));
        return facturaMapper.toDTO(entity);
    }

    // Las búsquedas paginadas no se cachean directamente
    // Un alumno solo ve sus propias facturas
    public Page<FacturaDTO> getAll(Pageable pageable) {
        Page<Factura> pagina = usuarioActual.esSoloAlumno()
                ? facturaRepository.findByAlumno_IdUsuarioAndActivoTrue(usuarioActual.id(), pageable)
                : facturaRepository.findAllByActivoTrue(pageable);
        return pagina.map(facturaMapper::toDTO);
    }

    // Las búsquedas avanzadas no se cachean directamente
    public Page<FacturaDTO> search(String texto, MetodoPago metodoPago, Pageable pageable) {
        // null busca en las de todos: si el token de un alumno no trae id, no debe encontrar ninguna
        Integer idAlumno = usuarioActual.esSoloAlumno() ? Objects.requireNonNullElse(usuarioActual.id(), -1) : null;
        return facturaRepository.search(texto, metodoPago, idAlumno, pageable).map(facturaMapper::toDTO);
    }

    // Lo facturado en el mes actual. Se suma en la base: no depende de cuántas facturas haya
    public ResumenMesDTO resumenDelMes() {
        YearMonth mes = YearMonth.now(ZONA);
        TotalesFacturas totales = facturaRepository.totalesEntre(mes.atDay(1), mes.atEndOfMonth());
        return new ResumenMesDTO(mes.toString(), totales.cantidad(), totales.total());
    }

    // Elimina el registro guardado en Redis al realizar el borrado lógico
    @Transactional
    @CacheEvict(value = "facturas", key = "#id")
    public void delete(Integer id) {
        Factura entity = facturaRepository.findByIdFacturaAndActivoTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("Factura no encontrada: " + id));
        entity.setActivo(false);
        facturaRepository.save(entity);

        // Si la inscripcion ya no tiene facturas activas, vuelve a quedar pendiente de pago y sin secretaria
        Inscripcion inscripcion = entity.getInscripcion();
        if (inscripcion != null
                && inscripcion.getEstadoPago() == EstadoPago.PAGADO
                && !facturaRepository.existeFacturaActivaDeInscripcion(inscripcion.getIdInscripcion())) {
            inscripcion.setEstadoPago(EstadoPago.PENDIENTE);
            inscripcion.setSecretaria(null);
            inscripcionRepository.save(inscripcion);
        }
    }

    // ---------- FUNCIONES AUXILIARES ----------

    private LocalDate hoy() {
        return LocalDate.now(ZONA);
    }

    private String validarRuc(String ruc) {
        if (ruc == null || ruc.isBlank()) {
            throw new IllegalArgumentException("El RUC es obligatorio");
        }
        String limpio = ruc.trim();
        if (limpio.length() > LARGO_MAXIMO_RUC) {
            throw new IllegalArgumentException("El RUC no puede tener más de " + LARGO_MAXIMO_RUC + " caracteres");
        }
        return limpio;
    }

    private MetodoPago validarMetodoPago(FacturaDTO dto) {
        if (dto.getMetodoPago() == null) {
            throw new IllegalArgumentException("El método de pago es obligatorio");
        }
        return MetodoPago.valueOf(dto.getMetodoPago().name());
    }

    private LocalDate validarFecha(LocalDate fecha) {
        if (fecha.isAfter(hoy())) {
            throw new IllegalArgumentException("La fecha de emisión no puede ser futura");
        }
        return fecha;
    }

    // La secretaria es siempre la del token, no la que venga en el body
    private Secretaria secretariaLogueada() {
        Integer id = usuarioActual.id();
        if (id == null) {
            throw new IllegalArgumentException("No se pudo identificar a la secretaria");
        }
        return secretariaRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("El usuario logueado no es una secretaria"));
    }

    private Alumno buscarAlumno(Integer idAlumno) {
        if (idAlumno == null) {
            throw new IllegalArgumentException("El alumno es obligatorio");
        }
        return alumnoRepository.findById(idAlumno)
                .filter(alumno -> Boolean.TRUE.equals(alumno.getActivo()))
                .orElseThrow(() -> new ResourceNotFoundException("Alumno no encontrado: " + idAlumno));
    }

    // null si la factura no cobra ninguna inscripción
    private Inscripcion buscarInscripcion(Integer idInscripcion, Alumno alumno) {
        if (idInscripcion == null) return null;

        Inscripcion inscripcion = inscripcionRepository.buscarActivaParaFacturar(idInscripcion)
                .orElseThrow(() -> new ResourceNotFoundException("Inscripcion no encontrada: " + idInscripcion));
        if (inscripcion.getEstadoPago() == EstadoPago.PAGADO) {
            throw new IllegalArgumentException("La inscripcion ya esta pagada");
        }
        if (!Objects.equals(alumno.getIdUsuario(), inscripcion.getAlumno().getIdUsuario())) {
            throw new IllegalArgumentException("La inscripcion no pertenece al alumno indicado");
        }
        return inscripcion;
    }

    // Una línea por concepto (materia / examen), con los costos guardados en la inscripción.
    // Son sin descuento: el descuento es la diferencia entre la suma de las líneas y el total.
    private List<DetallesFactura> lineasDeInscripcion(Inscripcion inscripcion) {
        Map<String, DetallesFactura> porConcepto = new LinkedHashMap<>();
        for (DetallesInscripcion detalle : inscripcion.getDetalles()) {
            String nombre = detalle instanceof DetalleExamen ? ConceptosDeInscripcion.EXAMEN : ConceptosDeInscripcion.MATERIA;
            DetallesFactura linea = porConcepto.computeIfAbsent(nombre, n -> nuevaLinea(conceptoDeInscripcion(n)));
            linea.setCantidad(linea.getCantidad() + 1);
            linea.setSubtotal(linea.getSubtotal() + detalle.getCosto());
        }
        return new ArrayList<>(porConcepto.values());
    }

    private Concepto conceptoDeInscripcion(String nombre) {
        return conceptoRepository.findFirstByNombreIgnoreCaseAndActivoTrueOrderByIdConcepto(nombre)
                .orElseThrow(() -> new IllegalArgumentException("No está configurado el concepto: " + nombre));
    }

    // Precio del concepto por cantidad; el subtotal del body se ignora. Los repetidos se juntan en una línea.
    private List<DetallesFactura> lineasDeOtrosConceptos(List<DetallesFacturaDTO> dtos) {
        if (dtos == null) return List.of();

        Map<Integer, DetallesFactura> porConcepto = new LinkedHashMap<>();
        for (DetallesFacturaDTO dto : dtos) {
            if (dto.getIdConcepto() == null) {
                throw new IllegalArgumentException("idConcepto es obligatorio en cada detalle de factura");
            }
            if (dto.getCantidad() == null || dto.getCantidad() < 1) {
                throw new IllegalArgumentException("La cantidad de cada concepto debe ser 1 o más");
            }
            Concepto concepto = conceptoRepository.findByIdConceptoAndActivoTrue(dto.getIdConcepto())
                    .orElseThrow(() -> new ResourceNotFoundException("Concepto no encontrado: " + dto.getIdConcepto()));
            if (ConceptosDeInscripcion.incluye(concepto.getNombre())) {
                throw new IllegalArgumentException(
                        "El concepto '" + concepto.getNombre() + "' solo se cobra a través de una inscripción");
            }
            if (concepto.getMontoBase() == null) {
                throw new IllegalArgumentException("El concepto '" + concepto.getNombre() + "' no tiene precio");
            }
            DetallesFactura linea = porConcepto.computeIfAbsent(concepto.getIdConcepto(), id -> nuevaLinea(concepto));
            long cantidad = (long) linea.getCantidad() + dto.getCantidad();
            linea.setCantidad(aEntero(cantidad));
            linea.setSubtotal(aEntero(cantidad * concepto.getMontoBase()));
        }
        return new ArrayList<>(porConcepto.values());
    }

    private DetallesFactura nuevaLinea(Concepto concepto) {
        DetallesFactura linea = new DetallesFactura();
        linea.setConcepto(concepto);
        linea.setCantidad(0);
        linea.setSubtotal(0);
        return linea;
    }

    private int aEntero(long valor) {
        if (valor > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("El monto de la factura es demasiado grande");
        }
        return (int) valor;
    }
}
