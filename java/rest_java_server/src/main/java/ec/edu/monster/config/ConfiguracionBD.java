package ec.edu.monster.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Conexión a la base de datos, leída del archivo {@code .env} (ver {@link Entorno}). No hay valores por
 * defecto: si falta algo, el error dice qué y dónde se buscó.
 *
 * <p>Variables: {@value #VARIABLE_URL} (URL JDBC sin usuario ni clave), {@value #VARIABLE_USUARIO} y
 * {@value #VARIABLE_CLAVE}. Quien abre la conexión ({@code AccesoDB}) añade a la URL los parámetros que
 * el código necesita siempre (por ejemplo la zona horaria), con {@link #conParametros}.
 *
 * <p>Al copiar la plantilla solo cambia, si se desea, el nombre de las variables (por ejemplo con el
 * prefijo del proyecto) y el {@code .env.example} que las documenta.
 */
public final class ConfiguracionBD {

    public static final String VARIABLE_URL = "DB_URL";
    public static final String VARIABLE_USUARIO = "DB_USER";
    public static final String VARIABLE_CLAVE = "DB_PASSWORD";

    private static Entorno entorno;

    private ConfiguracionBD() {
    }

    /** Lo llama {@link CicloVidaListener} al desplegar, con la ruta real de la aplicación como punto de partida. */
    public static synchronized void usarEntorno(Entorno cargado) {
        entorno = cargado;
    }

    /** El entorno cargado al desplegar; si nadie lo cargó (por ejemplo en una prueba manual), lo carga ahora. */
    public static synchronized Entorno entorno() {
        if (entorno == null) {
            entorno = Entorno.cargar();
        }
        return entorno;
    }

    /** La próxima lectura vuelve a cargar el {@code .env}. */
    public static synchronized void reiniciar() {
        entorno = null;
    }

    /** Valida que estén las tres variables; lanza {@link Entorno.ErrorEntorno} con la primera que falte. */
    public static void validar(Entorno cargado) {
        cargado.obligatorio(VARIABLE_URL);
        cargado.obligatorio(VARIABLE_USUARIO);
        cargado.obligatorio(VARIABLE_CLAVE);
    }

    /** Resumen para el registro de arranque (la clave nunca se muestra). */
    public static String describir(Entorno cargado) {
        return cargado.describir(VARIABLE_URL, VARIABLE_USUARIO, VARIABLE_CLAVE);
    }

    public static String url() {
        return entorno().obligatorio(VARIABLE_URL);
    }

    public static String usuario() {
        return entorno().obligatorio(VARIABLE_USUARIO);
    }

    public static String clave() {
        return entorno().obligatorio(VARIABLE_CLAVE);
    }

    /**
     * Devuelve la URL con los parámetros indicados ({@code nombre=valor}). Si la URL ya traía un parámetro
     * con ese nombre (sin distinguir mayúsculas), se reemplaza; los demás se conservan.
     * {@code serverTimezone} y {@code connectionTimeZone} son el mismo parámetro para el driver
     * (MySQL Connector/J 8.x) y se tratan como uno solo.
     */
    public static String conParametros(String url, String... parametros) {
        int interrogacion = url.indexOf('?');
        String base = interrogacion < 0 ? url : url.substring(0, interrogacion);
        List<String> existentes = new ArrayList<>();
        if (interrogacion >= 0 && interrogacion < url.length() - 1) {
            for (String par : url.substring(interrogacion + 1).split("&")) {
                if (!par.isBlank()) {
                    existentes.add(par);
                }
            }
        }
        for (String nuevo : parametros) {
            String clave = normalizar(nombre(nuevo));
            existentes.removeIf(par -> normalizar(nombre(par)).equals(clave));
            existentes.add(nuevo);
        }
        return existentes.isEmpty() ? base : base + "?" + String.join("&", existentes);
    }

    private static String nombre(String par) {
        int igual = par.indexOf('=');
        return igual < 0 ? par : par.substring(0, igual);
    }

    private static String normalizar(String nombre) {
        String minuscula = nombre.trim().toLowerCase(Locale.ROOT);
        return minuscula.equals("servertimezone") ? "connectiontimezone" : minuscula;
    }
}
