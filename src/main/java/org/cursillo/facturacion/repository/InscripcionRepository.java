package org.cursillo.facturacion.repository;

import jakarta.persistence.LockModeType;
import org.cursillo.commons.entities.Enums.EstadoPago;
import org.cursillo.commons.entities.Inscripciones.Inscripcion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface InscripcionRepository extends JpaRepository<Inscripcion, Integer> {

    // Bloquea la inscripción hasta terminar la transacción: si se intenta facturar dos veces
    // a la vez, la segunda espera y ya la encuentra PAGADA
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Inscripcion i where i.idInscripcion = :id and i.activo = true")
    Optional<Inscripcion> buscarActivaParaFacturar(@Param("id") Integer id);

    // Inscripciones de un alumno según su estado de pago, con sus detalles
    @Query("select distinct i from Inscripcion i "
            + "left join fetch i.detalles "
            + "left join fetch i.descuento "
            + "where i.alumno.idUsuario = :idAlumno "
            + "and i.estadoPago = :estado "
            + "and i.activo = true "
            + "order by i.fechaInscripcion desc, i.idInscripcion desc")
    List<Inscripcion> findByAlumnoYEstado(@Param("idAlumno") Integer idAlumno,
                                          @Param("estado") EstadoPago estado);
}
