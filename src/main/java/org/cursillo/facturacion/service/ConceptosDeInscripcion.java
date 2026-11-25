package org.cursillo.facturacion.service;

import java.util.Locale;

/**
 * Conceptos que el sistema busca por su nombre: ms-inscripciones toma de ahí el costo por defecto
 * y ms-facturas arma con ellos las líneas de una inscripción. No se pueden renombrar ni eliminar.
 */
final class ConceptosDeInscripcion {

    static final String MATERIA = "materia";
    static final String EXAMEN = "examen";

    private ConceptosDeInscripcion() {
    }

    static boolean incluye(String nombre) {
        if (nombre == null) return false;
        String limpio = nombre.trim().toLowerCase(Locale.ROOT);
        return limpio.equals(MATERIA) || limpio.equals(EXAMEN);
    }
}
