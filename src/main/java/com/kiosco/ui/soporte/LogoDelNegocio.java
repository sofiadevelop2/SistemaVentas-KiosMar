package com.kiosco.ui.soporte;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;

/**
 * Lee el logo del local (la ruta guardada en Configuración) y lo achica para mostrarlo.
 * Lo usan el login (logo grande) y la cabecera del menú lateral (logo chico).
 *
 * Se lee con {@link ImageIO} cada vez, sin caché: si se cambia el logo en Configuración,
 * la próxima lectura ya trae la imagen nueva aunque el archivo tenga el mismo nombre.
 */
public final class LogoDelNegocio {

    private LogoDelNegocio() {
    }

    /**
     * Devuelve el logo achicado para que entre en anchoMaximo x altoMaximo (nunca se agranda),
     * o null si no hay logo configurado, el archivo no existe o no es una imagen válida.
     */
    public static ImageIcon escalado(String rutaLogo, int anchoMaximo, int altoMaximo) {
        if (rutaLogo == null || rutaLogo.trim().isEmpty()) return null;
        File archivo = new File(rutaLogo.trim());
        if (!archivo.isFile()) return null;

        BufferedImage original;
        try {
            original = ImageIO.read(archivo);
        } catch (Exception ex) {
            return null;
        }
        if (original == null) return null;

        int ancho = original.getWidth();
        int alto = original.getHeight();
        if (ancho <= 0 || alto <= 0) return null;
        double escala = Math.min((double) anchoMaximo / ancho, (double) altoMaximo / alto);
        if (escala > 1) escala = 1; // no agrandar
        int anchoNuevo = Math.max(1, (int) Math.round(ancho * escala));
        int altoNuevo = Math.max(1, (int) Math.round(alto * escala));

        BufferedImage achicada = new BufferedImage(anchoNuevo, altoNuevo, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = achicada.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(original, 0, 0, anchoNuevo, altoNuevo, null);
        g.dispose();
        return new ImageIcon(achicada);
    }
}
