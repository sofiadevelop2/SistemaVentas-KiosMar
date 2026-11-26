package com.kiosco.model;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.Table;
import java.time.LocalDateTime;

// ═══════════════════════════════════════════════════════════════════════════════
// QUÉ ES ESTE ARCHIVO
// REPRESENTA a una persona que usa el sistema (una fila de la tabla usuarios).
//
// Ej: rocio, Rocío Gómez, rol VENDEDOR.
// La contraseña se guarda como huella BCrypt, nunca el texto: ni mirando la base se puede leer.
// Guarda también los intentos fallidos y hasta cuándo está bloqueado (5 errores → 15 minutos;
// lo aplica UsuarioService). Tabla: usuarios.
//
// Quién lo usa:
//   - AuditoriaDAO, ClienteDAO, MovimientoStockDAO y otros DAO (lee y guarda en la base).
//   - AuditoriaService, BackupService, CajaService y otros services.
//   - pantallas: AperturaCajaDialog, BloqueoInactividad, CambiarPasswordDialog y otras.
//   - otras clases del modelo: Auditoria, CajaMovimiento, CajaTurno y más.
//
// PALABRAS QUE VAS A VER ACÁ
// - @Entity: "esta clase es una tabla de la base". Cada objeto = una fila.
// - Hibernate / JPA: la herramienta que pasa estos objetos a filas de la base, y al revés.
// - @Table(name = "..."): el nombre de la tabla en MySQL.
// - @Column(name = "..."): a qué columna de la tabla va este dato. nullable = false → obligatorio; length → largo máximo.
// - insertable / updatable = false: ese dato lo pone la base, Java no lo escribe.
// - @ManyToOne: "muchos de estos apuntan a uno de aquellos". Ej: muchas ventas → un cliente.
// - @JoinColumn(name = "..."): la columna que guarda el número de lo otro. Ej: cliente_id.
// - EAGER: lo relacionado se trae siempre, junto.
// - extends EntidadBase: hereda el id (el número único) de EntidadBase.
// - LocalDateTime: fecha y hora. LocalDate: solo fecha.
// - Boolean (con mayúscula): sí / no / vacío (null). boolean (minúscula): solo sí / no.
// - get... / set...: leer / cambiar un dato del objeto (getNombre, setNombre).
// - toString(): cómo se ve el objeto como texto (por ejemplo, en un combo).
// - @SuppressWarnings("unused"): "no avisar que no se usa" (el dato está para que la clase sea igual a la tabla).
// - null: "nada" (no hay valor).
// ═══════════════════════════════════════════════════════════════════════════════
@Entity
@Table(name = "usuarios")
public class Usuario extends EntidadBase {

    // Nombre con el que se inicia sesión; es único.
    @Column(name = "username", nullable = false, unique = true, length = 50)
    private String username;

    // La columna de la base se llama "password"; en Java es passwordHash (hash BCrypt).
    @Column(name = "password", nullable = false, length = 255)
    private String passwordHash;

    // Datos personales: el nombre es obligatorio; apellido y email son opcionales.
    @Column(name = "nombre", nullable = false, length = 100)
    private String nombre;

    @Column(name = "apellido", length = 100)
    private String apellido;

    @Column(name = "email", length = 100)
    private String email;

    // Muchos usuarios -> un rol. EAGER: el rol se necesita en casi toda operación de
    // seguridad, así que se carga junto con el usuario.
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "rol_id", nullable = false)
    private Rol rol;

    // Si es false o null, el usuario no está habilitado. Es Boolean (objeto) y no boolean
    // porque la columna admite NULL; ver isActivo().
    @Column(name = "activo")
    private Boolean activo;

    // La base de datos asigna el valor por defecto (la fecha y hora de ese momento); Java no lo escribe.
    // Nadie lo lee en Java: está para que la clase sea igual a la tabla (lo llena la base).
    @SuppressWarnings("unused")
    @Column(name = "fecha_creacion", insertable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    // Indica que el usuario debe cambiar su contraseña en el próximo inicio de sesión
    // (al crearlo o tras un reseteo). Se guarda en la base: se lee al entrar.
    @Column(name = "debe_cambiar_password")
    private boolean debeCambiarPassword;

    // Intentos fallidos consecutivos de inicio de sesión; vuelve a 0 al autenticar con
    // éxito. Se guarda en la base y no en memoria a propósito: si no, reiniciar el
    // programa reiniciaría el contador y se podrían probar contraseñas sin límite.
    @Column(name = "intentos_fallidos")
    private int intentosFallidos;

    // Momento hasta el cual el usuario queda bloqueado tras superar el máximo de
    // intentos. null = no bloqueado.
    @Column(name = "bloqueado_hasta")
    private LocalDateTime bloqueadoHasta;

    // Constructor vacío (lo usa Hibernate al leer de la base); deja el cambio de contraseña y los intentos fallidos en su valor inicial.
    public Usuario() {
        this.debeCambiarPassword = false;
        this.intentosFallidos = 0;
    }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    // No hay getPassword()/setPassword() a propósito, para no escribir una contraseña en
    // texto plano sobre passwordHash. La contraseña sólo se fija mediante
    // UsuarioService.save(Usuario, String, Usuario) o updatePassword(), que la hashean con
    // BCrypt. setPasswordHash() recibe un hash ya calculado, nunca texto plano.
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public boolean isDebeCambiarPassword() { return debeCambiarPassword; }
    public void setDebeCambiarPassword(boolean debeCambiarPassword) { this.debeCambiarPassword = debeCambiarPassword; }

    public int getIntentosFallidos() { return intentosFallidos; }
    public void setIntentosFallidos(int intentosFallidos) { this.intentosFallidos = intentosFallidos; }

    public LocalDateTime getBloqueadoHasta() { return bloqueadoHasta; }
    public void setBloqueadoHasta(LocalDateTime bloqueadoHasta) { this.bloqueadoHasta = bloqueadoHasta; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getApellido() { return apellido; }
    public void setApellido(String apellido) { this.apellido = apellido; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public Rol getRol() { return rol; }
    public void setRol(Rol rol) { this.rol = rol; }

    // Seguro si está vacío: la columna admite NULL, y un usuario sin marca no está activo.
    public boolean isActivo() { return activo != null && activo; }
    public void setActivo(boolean activo) { this.activo = activo; }

    // Nombre y apellido; si no hay apellido, sólo el nombre.
    public String getNombreCompleto() {
        if (apellido == null || apellido.isEmpty()) return nombre;
        return nombre + " " + apellido;
    }

    // Indica si el rol del usuario es el de administrador. Se usa, por ejemplo, para
    // permitir vender con stock insuficiente: sólo el administrador puede hacerlo.
    public boolean isAdmin() {
        // Comparación exacta del nombre del rol (ver Roles.esAdministrador), no "contiene ADMIN".
        return rol != null && com.kiosco.util.Roles.esAdministrador(rol.getNombre());
    }

    // Devuelve el nombre de usuario, para mostrarlo en listas y combos de pantalla.
    @Override
    public String toString() {
        return username;
    }
}
