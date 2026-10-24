package com.kiosco.ui.soporte;

import com.kiosco.util.ValidationUtils;
import org.junit.Test;

import javax.swing.JTextField;
import java.awt.event.FocusEvent;

import static org.junit.Assert.*;

/**
 * Pruebas de {@code Formularios.validarAlSalir}: el campo se marca en rojo con el motivo solo si
 * se escribió algo y está mal, y se limpia cuando se corrige. No necesitan pantalla.
 */
public class FormulariosTest {

    private void salirDelCampo(JTextField campo) {
        FocusEvent perdido = new FocusEvent(campo, FocusEvent.FOCUS_LOST);
        for (java.awt.event.FocusListener l : campo.getFocusListeners()) l.focusLost(perdido);
    }

    /** Un campo que nadie tocó no se marca, aunque esté vacío y sea obligatorio. */
    @Test
    public void campoSinTocar_noSeMarca() {
        JTextField campo = new JTextField();
        Formularios.validarAlSalir(campo, v -> ValidationUtils.validarObligatorio(v, "Nombre"));
        salirDelCampo(campo);
        assertFalse(Formularios.tieneError(campo));
    }

    /** Un valor inválido escrito por la persona marca el campo y deja el motivo como ayuda. */
    @Test
    public void valorInvalido_marcaElCampoConElMotivo() {
        JTextField campo = new JTextField();
        Formularios.validarAlSalir(campo, v -> ValidationUtils.validarEmail(v, "Email"));
        campo.setText("ana@");
        salirDelCampo(campo);
        assertTrue(Formularios.tieneError(campo));
        assertNotNull(campo.getToolTipText());
    }

    /** Al corregir el valor, la marca y la ayuda desaparecen. */
    @Test
    public void alCorregir_seLimpiaLaMarca() {
        JTextField campo = new JTextField();
        Formularios.validarAlSalir(campo, v -> ValidationUtils.validarEmail(v, "Email"));
        campo.setText("ana@");
        salirDelCampo(campo);
        campo.setText("ana@correo.com");
        salirDelCampo(campo);
        assertFalse(Formularios.tieneError(campo));
        assertNull(campo.getToolTipText());
    }
}
