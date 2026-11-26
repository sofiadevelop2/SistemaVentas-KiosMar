package com.kiosco.util;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// NOMBRA los roles del sistema (ADMINISTRADOR, VENDEDOR), igual que en la base.
//
// Ej: se escribe Roles.ADMINISTRADOR en vez de "ADMINISTRADOR" a mano (así no hay errores de tipeo).
// Un rol junta permisos; cada usuario tiene uno. Qué puede hacer cada rol lo decide
// GestorDePermisos con la base; acá solo están los nombres.
//
// Quién lo usa: UsuarioService y algunas pantallas.
//
// PALABRAS QUE VAS A VER ACÁ
// - static final String: un texto fijo que no cambia nunca.
// - equalsIgnoreCase: comparar textos sin importar mayúsculas.
// ═══════════════════════════════════════════════════════════════════════════════
public final class Roles {

    // El dueño o encargado: maneja usuarios y controla todo.
    public static final String ADMINISTRADOR = "ADMINISTRADOR";
    // El que atiende el mostrador y vende.
    public static final String VENDEDOR      = "VENDEDOR";

    private Roles() {
        // Clase de utilidades: no se instancia
    }

    // ¿Este rol es el de administrador?
    // Ejemplos: "administrador" → true; "ADMINISTRATIVO" → false; null → false.
    // Se compara el nombre exacto (sin importar mayúsculas), no "contiene ADMIN": si no, un rol
    // "ADMINISTRATIVO" con permisos de vendedor pasaría por administrador.
    public static boolean esAdministrador(String nombreRol) {
        return nombreRol != null && nombreRol.trim().equalsIgnoreCase(ADMINISTRADOR);
    }
}
