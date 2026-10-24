package com.kiosco.ui.soporte;

import org.junit.Test;

import javax.swing.*;

import static org.junit.Assert.*;

/** Barras de arriba de los listados: mismo alto para todos los controles y renglón nuevo si no entran. */
public class FilaDeControlesTest {

    @Test
    public void botonCampoYFecha_quedanDelMismoAlto() {
        JPanel fila = FilaDeControles.panel();
        JButton buscar = new JButton("Buscar");
        JTextField campo = new JTextField(20);
        JSpinner fecha = Theme.dateSpinner(java.time.LocalDate.of(2026, 10, 1));
        fila.add(buscar);
        fila.add(campo);
        fila.add(fecha);
        fila.setSize(fila.getPreferredSize());
        fila.doLayout();

        int alto = Math.max(buscar.getPreferredSize().height,
            Math.max(campo.getPreferredSize().height, fecha.getPreferredSize().height));
        assertEquals(alto, buscar.getHeight());
        assertEquals(alto, campo.getHeight());
        assertEquals(alto, fecha.getHeight());
    }

    @Test
    public void conPocoAncho_bajaDeRenglonSinCortar() {
        JPanel fila = FilaDeControles.panel();
        JButton[] botones = new JButton[6];
        for (int i = 0; i < botones.length; i++) fila.add(botones[i] = new JButton("Acción " + i));

        fila.setSize(10_000, 1);
        int altoUnRenglon = fila.getPreferredSize().height;

        // Un ancho donde solo entran un par de botones por renglón.
        fila.setSize(botones[0].getPreferredSize().width * 2 + 40, 1);
        int altoAngosto = fila.getPreferredSize().height;
        assertTrue("Con poco ancho pide más alto (más renglones)", altoAngosto > altoUnRenglon);

        fila.setSize(fila.getWidth(), altoAngosto);
        fila.doLayout();
        JButton ultimo = botones[botones.length - 1];
        assertTrue("El último botón queda dentro del panel",
            ultimo.getX() + ultimo.getWidth() <= fila.getWidth()
                && ultimo.getY() + ultimo.getHeight() <= fila.getHeight());
    }
}
