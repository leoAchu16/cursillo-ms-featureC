package org.cursillo.facturacion.service;

import org.cursillo.commons.dto.ConceptoDTO;
import org.cursillo.commons.entities.Conceptos.Concepto;
import org.cursillo.facturacion.exception.ResourceNotFoundException;
import org.cursillo.facturacion.mapper.ConceptoMapper;
import org.cursillo.facturacion.repository.ConceptoRepository;
import org.springframework.cache.annotation.CacheEvict; // Agregado
import org.springframework.cache.annotation.CachePut;   // Agregado
import org.springframework.cache.annotation.Cacheable; // Agregado
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
public class ConceptoService {

    private static final int LARGO_MAXIMO_NOMBRE = 100;

    private final ConceptoRepository repository;
    private final ConceptoMapper mapper;

    public ConceptoService(ConceptoRepository repository, ConceptoMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @CachePut(value = "conceptos", key = "#result.idConcepto")
    public ConceptoDTO create(ConceptoDTO dto) {
        String nombre = validarNombre(dto.getNombre());
        Integer montoBase = validarMonto(dto.getMontoBase());
        validarNombreLibre(nombre, 0);

        Concepto entity = new Concepto();
        entity.setNombre(nombre);
        entity.setMontoBase(montoBase);
        return mapper.toDTO(repository.save(entity));
    }

    // Actualiza el objeto en Redis si existe, o guarda el nuevo valor resultante
    @CachePut(value = "conceptos", key = "#id")
    public ConceptoDTO update(Integer id, ConceptoDTO dto) {
        Concepto existente = buscarActivo(id);
        String nombre = validarNombre(dto.getNombre());
        Integer montoBase = validarMonto(dto.getMontoBase());

        // Si el nombre no cambia no se controla: así se puede corregir el monto de un concepto ya repetido
        if (!nombre.equalsIgnoreCase(existente.getNombre().trim())) {
            if (ConceptosDeInscripcion.incluye(existente.getNombre())) {
                throw new IllegalArgumentException("El concepto '" + existente.getNombre()
                        + "' lo usan las inscripciones: no se le puede cambiar el nombre");
            }
            validarNombreLibre(nombre, id);
        }

        existente.setNombre(nombre);
        existente.setMontoBase(montoBase);
        return mapper.toDTO(repository.save(existente));
    }

    // Busca primero en Redis (clave conceptos::<id>). Si no existe, consulta Supabase y lo guarda en Redis.
    @Cacheable(value = "conceptos", key = "#id")
    public ConceptoDTO getById(Integer id) {
        return mapper.toDTO(buscarActivo(id));
    }

    // Sin caché: Las búsquedas y paginados no se cachean directamente
    public Page<ConceptoDTO> getAll(Pageable pageable) {
        return repository.findAllByActivoTrue(pageable).map(mapper::toDTO);
    }

    // Sin caché: Las búsquedas y paginados no se cachean directamente
    public Page<ConceptoDTO> search(String nombre, Pageable pageable) {
        return repository.search(nombre, pageable).map(mapper::toDTO);
    }

    // Elimina el registro guardado en Redis cuando se realiza el borrado lógico
    @CacheEvict(value = "conceptos", key = "#id")
    public void delete(Integer id) {
        Concepto entity = buscarActivo(id);
        // Si está repetido se puede eliminar, siempre que quede otro con el mismo nombre
        if (ConceptosDeInscripcion.incluye(entity.getNombre())
                && !repository.existeOtroConNombre(entity.getNombre(), id)) {
            throw new IllegalArgumentException("El concepto '" + entity.getNombre()
                    + "' lo usan las inscripciones: no se puede eliminar");
        }
        entity.setActivo(false); // borrado lógico
        repository.save(entity);
    }

    // ---------- FUNCIONES AUXILIARES ----------

    private Concepto buscarActivo(Integer id) {
        return repository.findByIdConceptoAndActivoTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("Concepto no encontrado: " + id));
    }

    private String validarNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("El nombre del concepto es obligatorio");
        }
        String limpio = nombre.trim();
        if (limpio.length() > LARGO_MAXIMO_NOMBRE) {
            throw new IllegalArgumentException("El nombre no puede tener más de " + LARGO_MAXIMO_NOMBRE + " caracteres");
        }
        return limpio;
    }

    private Integer validarMonto(Integer montoBase) {
        if (montoBase == null || montoBase < 0) {
            throw new IllegalArgumentException("El monto base debe ser un número mayor o igual a 0");
        }
        return montoBase;
    }

    private void validarNombreLibre(String nombre, Integer idExcluido) {
        if (repository.existeOtroConNombre(nombre, idExcluido)) {
            throw new IllegalArgumentException("Ya existe un concepto con el nombre '" + nombre + "'");
        }
    }
}