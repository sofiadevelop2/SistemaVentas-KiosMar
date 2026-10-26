# Cómo leer el código de KiosMar (si aprendiste Java básico)

Si aprendiste Java con ejercicios como `verificarEstabilidad(Nodo aux)`, ya sabés lo
importante: variables, `if`, métodos, clases. Lo que asusta en KiosMar es **todo lo que rodea**
al código: comentarios largos, `@`, `throws`, `static final`, clases dentro de clases. Esta guía
explica esas piezas con `service/BackupService.java` como ejemplo, y al final da una receta para
explicar cualquier método en 3 frases.

**Regla de oro:** más de la mitad de las líneas de `BackupService` son **comentarios**. Si los
tapás, el código que queda es corto y de nivel básico.

---

## 1. El mapa de cualquier archivo

Todos los archivos de KiosMar siguen el mismo orden. Si sabés en qué parte estás, sabés qué
estás leyendo.

```
package com.kiosco.service;          ← 1. En qué carpeta (paquete) vive esta clase
import java.io.File; ...             ← 2. Qué clases de otros lados usa
/** Copia de seguridad ... */        ← 3. Comentario que explica la clase (Javadoc)
public class BackupService {         ← 4. La clase
    private static final int RETENCION = 30;      ← 5. Constantes (valores fijos)
    private final UsuarioService usuarioService;  ← 6. Campos (lo que la clase "tiene")
    public BackupService() { ... }                ← 7. Constructor (se ejecuta con new)
    public File ejecutarBackup(...) { ... }       ← 8. Métodos públicos (lo que otros usan)
    private void borrarBackupsViejos(...) { ... } ← 9. Métodos privados (ayudantes internos)
    private static class ConexionInfo { ... }     ← 10. Clases chiquitas de apoyo
}
```

Para entender qué hace una clase, alcanza con leer **3 y 8**: el comentario de arriba y los
nombres de los métodos públicos. El resto es el "cómo".

---

## 2. Los símbolos que no te enseñaron

### Comentarios

| Lo que ves | Qué es | ¿Lo ejecuta Java? |
|---|---|---|
| `// texto` | Comentario de una línea. | No |
| `/* texto */` | Comentario de varias líneas. | No |
| `/** texto */` | **Javadoc**: comentario de documentación. Va arriba de una clase o método y explica para qué sirve. | No |
| `<p>`, `<ul>`, `<li>` dentro de `/** */` | HTML para que la documentación se vea con párrafos y viñetas. | No |
| `{@code db.url}` dentro de `/** */` | "Esto es código": se muestra en otra letra. | No |
| `{@link #ejecutarBackup}` dentro de `/** */` | Un link a otro método. | No |

### Las `@`: hay DOS usos distintos

**a) Dentro de un comentario `/** */` son etiquetas de documentación.** No hacen nada, solo
ordenan la explicación:

```java
/**
 * @param carpetaDestino carpeta donde guardar el .sql     ← qué recibe
 * @return el archivo de backup creado                     ← qué devuelve
 * @throws BackupException si mysqldump no se encuentra    ← qué error puede dar
 */
```

**b) Fuera de los comentarios son anotaciones:** etiquetas que le dan información a Java o a una
librería.

| Anotación | Qué le dice a quién | Dónde |
|---|---|---|
| `@Override` | A Java: "este método reemplaza uno de la clase padre". Si te equivocás en el nombre, avisa. | Pantallas, renderers |
| `@Entity`, `@Table`, `@Column` | A Hibernate: "esta clase es una tabla; este campo, una columna". | `model/` |
| `@Test` | A JUnit: "esto es un test, correlo". | `src/test/` |

### `throw` y `throws`: lanzar errores

En Java básico, si algo sale mal capaz devolvías `false` o `-1`. En KiosMar se **lanza una
excepción**: un objeto que representa el error y corta el método.

```java
// throw (sin s) = LANZAR el error ahora
throw new BackupException("No hay permiso de escritura en: " + carpeta);

// throws (con s) = AVISAR en la firma que este método puede lanzar ese error
public File ejecutarBackup(...) throws BackupException {
```

Quien llama a ese método lo atrapa con `try/catch` y muestra el mensaje:

```java
try {
    servicio.ejecutarBackup(carpeta, usuario);   // intento
} catch (BackupException e) {
    mostrar(e.getMessage());                      // si falló, muestro por qué
} finally {
    // esto corre SIEMPRE, haya fallado o no (por ejemplo, borrar un archivo temporal)
}
```

**Analogía:** `throw` es tirar una pelota; `throws` es el cartel en la puerta que dice "acá
pueden volar pelotas"; `catch` es quien la ataja.

### Palabras de la declaración

| Lo que ves | Qué significa |
|---|---|
| `private static final int RETENCION = 30;` | Una **constante**: `private` (solo esta clase la ve), `static` (es una sola para todos), `final` (no cambia). Se escribe en MAYÚSCULAS. Es "el 30" con nombre, para no tener un número suelto en el medio del código. |
| `private final UsuarioService usuarioService;` | Un **campo** que se asigna una vez en el constructor y no cambia. |
| `this.usuarioService = new UsuarioService();` | `this.` = "el campo de este objeto" (para no confundirlo con una variable local). |
| `public static class BackupException extends Exception` | Una clase **dentro** de otra. Es un tipo de error propio del backup. `extends Exception` = "es un error". |

### Símbolos de Java moderno

| Lo que ves | Qué es | En palabras |
|---|---|---|
| `(dir, nombre) -> nombre.endsWith(".sql")` | **Lambda**: una función corta escrita en el lugar. | "Para cada archivo, quedate con los que terminan en .sql". |
| `File::lastModified` | **Referencia a método**: igual que la lambda `f -> f.lastModified()`. | "Ordená por fecha de modificación". |
| `condicion ? a : b` | **Operador ternario**: un `if/else` en una línea. | `password == null ? "" : password` = "si es null, vacío; si no, la contraseña". |
| `catch (IOException \| InterruptedException e)` | Atrapa **dos** tipos de error con el mismo bloque. | "Si falla por esto o por aquello, hacé lo mismo". |
| `List<Venta>` | **Genérico**: lista que solo guarda `Venta`. | "Una lista de ventas". |

### Lo que NO es Java aunque esté adentro de un archivo Java

En `generarScriptTareaProgramada` aparece esto:

```java
"@echo off\r\n" +
"for /f \"tokens=1-3 delims=/ \" %%a in ('date /t') do set FECHA=%%c-%%b-%%a\r\n" +
```

**Eso es un texto (`String`) entre comillas.** Java no lo ejecuta: lo escribe tal cual en un
archivo `backup_diario.bat`, que después ejecuta Windows. `@echo off`, `for /f`, `%%a` son
comandos de Windows, no de Java.
- `\r\n` es "salto de línea" (Enter) dentro de un texto.
- `\"` es una comilla dentro del texto (si no, Java pensaría que el texto terminó).

Igual con `Pattern.compile("jdbc:mysql://([^:/]+):(\\d+)/([^?]+)")`: lo de adentro es una
**expresión regular** (un patrón de texto). Se lee: "jdbc:mysql://, después el host, dos
puntos, el puerto (números), barra, el nombre de la base".

---

## 3. `BackupService` traducido a castellano

**Para qué existe:** hacer una copia de toda la base de datos en un archivo `.sql`, para no perder
nada si se rompe la PC.

| Método | Qué hace, en una frase |
|---|---|
| `ejecutarBackup(carpeta, ruta, usuario)` | Hace la copia ahora y devuelve el archivo creado. |
| `ejecutarBackup(carpeta, usuario)` | Lo mismo, pero busca solo dónde está instalado `mysqldump`. |
| `generarScriptTareaProgramada(...)` | Crea un `.bat` para que Windows haga la copia solo, todos los días. |
| `exigirConfiguracionSistema(usuario)` *(privado)* | Si el usuario no tiene permiso, corta con un error. |
| `correrMysqldump(...)` *(privado)* | Ejecuta el programa `mysqldump` de MySQL y revisa que haya salido bien. |
| `borrarBackupsViejos(carpeta)` *(privado)* | Deja solo las 30 copias más nuevas. |
| `leerConexion()` *(privado)* | Lee usuario, clave y base del `.env`. |
| `crearCarpetaPrivada(carpeta)` *(privado)* | Crea la carpeta y la deja visible solo para el dueño. |
| `validarRutaParaBat(ruta)` *(privado)* | Rechaza rutas con comillas o saltos de línea (podrían meter comandos en el `.bat`). |
| `ConexionInfo` *(clase)* | Una "cajita" con host, puerto, base, usuario y contraseña. |
| `BackupException` *(clase)* | El tipo de error del backup, con un mensaje listo para mostrar. |

**El recorrido de `ejecutarBackup`, sin código:**
1. ¿Tiene permiso? Si no → error.
2. ¿Existe la carpeta y se puede escribir? Si no → error.
3. Lee los datos de conexión y arma el nombre `kiosco_ventas_FECHA_HORA.sql`.
4. Guarda la contraseña en un archivo temporal privado (para que no se vea en la lista de
   procesos).
5. Ejecuta `mysqldump`, que escribe la copia en el archivo.
6. Si salió mal o el archivo quedó vacío → lo borra y da error.
7. Si salió bien → deja el archivo privado, borra las copias viejas y lo devuelve.
8. Siempre (`finally`) → borra el archivo temporal con la contraseña.

---

## 4. El mismo código, estilo facultad vs. estilo KiosMar

Es la misma idea escrita de dos formas.

**Estilo facultad:**
```java
public static boolean hayPermiso(Usuario u) {
    boolean ok = false;
    if (u != null) {
        if (u.rol.equals("ADMINISTRADOR")) {
            ok = true;
        }
    }
    return ok;
}
// y quien llama: if (!hayPermiso(u)) { System.out.println("sin permiso"); return; }
```

**Estilo KiosMar** (`exigirConfiguracionSistema`):
```java
private void exigirConfiguracionSistema(Usuario usuario) {
    if (!usuarioService.hasPermission(usuario, Permisos.CONFIGURACION_SISTEMA)) {
        throw new SinPermisoException(Permisos.CONFIGURACION_SISTEMA,
            "No tiene permiso para hacer backups ni configurar el sistema.");
    }
}
```

**Diferencias:**
- **No devuelve `boolean`: si no hay permiso, lanza un error.** Así nadie puede "olvidarse" de
  chequear el resultado.
- **No compara textos sueltos (`"ADMINISTRADOR"`).** Pregunta al servicio de usuarios por un
  permiso con nombre (`Permisos.CONFIGURACION_SISTEMA`), así cambiar los permisos de un rol no
  obliga a tocar el código.
- **El nombre dice lo que hace:** `exigir...` = "si no se cumple, corta".

---

## 5. Cómo leer los nombres

Los nombres siguen patrones. Si los conocés, el nombre ya te dice qué hace el método:

| Empieza con... | Significa | Ejemplo |
|---|---|---|
| `exigir...` | Chequea algo; si no se cumple, lanza error. | `exigirConfiguracionSistema` |
| `validar...` | Revisa que un dato sea correcto; si no, error. | `validarRutaParaBat` |
| `leer...`, `get...`, `find...`, `buscar...` | Trae datos, no cambia nada. | `leerConexion`, `findByFecha` |
| `crear...`, `registrar...`, `guardar...` | Crea o guarda algo. | `crearCarpetaPrivada`, `registrarPagoDeuda` |
| `ejecutar...`, `procesar...` | Hace una operación completa. | `ejecutarBackup`, `procesarVentaCompleta` |
| `es...`, `hay...`, `tiene...` | Pregunta sí/no (devuelve `boolean`). | `hayConexion`, `esPagada` |
| `MAYÚSCULAS` | Constante. | `RETENCION`, `FORMATO_ARCHIVO` |

---

## 6. Receta: explicar cualquier método en 3 frases

Cuando te pregunten "¿qué hace este método?", contestá así:

1. **Qué recibe:** mirá los parámetros (o el `@param`).
   *"Recibe la carpeta donde guardar y el usuario que lo pide."*
2. **Qué hace:** leé el nombre y los comentarios numerados (`// 1)`, `// 2)`...).
   *"Chequea el permiso, ejecuta mysqldump y guarda la copia con fecha y hora."*
3. **Qué devuelve o qué error da:** mirá el tipo antes del nombre y el `throws` (o el `@return`
   y el `@throws`).
   *"Devuelve el archivo creado; si algo falla, lanza BackupException con el motivo."*

Con eso alcanza. Nadie espera que expliques cada línea: se espera que sepas **para qué está**
cada parte y **dónde** buscar el detalle.
