package com.kiosco.ui;

import com.kiosco.ui.soporte.Formularios;

import javax.swing.JComboBox;
import javax.swing.JTextField;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Al apretar Guardar, todos los obligatorios vacíos se marcan en rojo de una vez, y el rojo se
 * va solo apenas se completa el campo (al escribir o al elegir en el combo).
 */
public class FormulariosObligatoriosTest {

    @Test
    public void marcaLosVacios_yElRojoSeVaAlCompletar() {
        JTextField nombre = new JTextField();
        JTextField cuit = new JTextField("30-70000001-6");
        JComboBox<String> rol = new JComboBox<>(new String[] {"VENDEDOR", "ENCARGADO"});
        rol.setSelectedItem(null);

        assertFalse(Formularios.marcarObligatoriosVacios(nombre, cuit, rol));
        assertTrue("Nombre vacío: en rojo", Formularios.tieneError(nombre));
        assertFalse("CUIT completo: normal", Formularios.tieneError(cuit));
        assertTrue("Rol sin elegir: en rojo", Formularios.tieneError(rol));

        nombre.setText("Distribuidora Norte");
        rol.setSelectedIndex(0);
        assertFalse("Al escribir se va el rojo", Formularios.tieneError(nombre));
        assertFalse("Al elegir se va el rojo", Formularios.tieneError(rol));
        assertTrue(Formularios.marcarObligatoriosVacios(nombre, cuit, rol));
    }

    @Test
    public void unRojoPorFormatoInvalido_noLoSacaElControlDeVacios() {
        JTextField email = new JTextField("sin-arroba");
        Formularios.marcarError(email, "El formato del Email es incorrecto.");

        assertTrue(Formularios.marcarObligatoriosVacios(email));
        assertTrue("Sigue marcado por el formato", Formularios.tieneError(email));
    }
}
