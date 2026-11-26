package com.kiosco.ui.soporte;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// Lee el logo del local (la ruta está en Configuración) y lo achica.
// Ejemplo: el login lo muestra grande y el menú de la izquierda, chico.
// Se lee cada vez (sin guardarlo en memoria): si se cambia el logo, se ve enseguida.
//
// Quién lo usa: LoginFrame, MainWindow.
//
// PALABRAS QUE VAS A VER ACÁ
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
public final class LogoDelNegocio {

    private LogoDelNegocio() {
    }

    // El logo achicado para que entre en ese tamaño, sin deformarlo y sin agrandarlo nunca.
    // Ejemplo: logo de 800 × 400 y lugar de 200 × 200 → queda de 200 × 100.
    // 1) Leer el archivo (si no hay ruta, no existe o no es una imagen: null, y la pantalla sigue sin logo).
    // 2) Calcular la escala: la que hace entrar el ancho y el alto, como mucho 1.
    // 3) Dibujarlo achicado, con buena calidad.
    public static ImageIcon escalado(String rutaLogo, int anchoMaximo, int altoMaximo) {
        // 1) Leer el archivo.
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

        // 2) La escala.
        int ancho = original.getWidth();
        int alto = original.getHeight();
        if (ancho <= 0 || alto <= 0) return null;
        double escala = Math.min((double) anchoMaximo / ancho, (double) altoMaximo / alto);
        if (escala > 1) escala = 1; // no agrandar
        int anchoNuevo = Math.max(1, (int) Math.round(ancho * escala));
        int altoNuevo = Math.max(1, (int) Math.round(alto * escala));

        // 3) Dibujarlo achicado.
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
