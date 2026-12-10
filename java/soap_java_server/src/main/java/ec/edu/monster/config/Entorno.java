package ec.edu.monster.config;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Lector genérico de configuración y secretos desde un archivo {@code .env}.
 *
 * <p><b>Núcleo de plantilla:</b> no conoce ningún proyecto ni sus variables. Se copia sin
 * cambios a cada proyecto (junto con {@code EntornoTest}), solo con el JDK. Las variables
 * de cada proyecto se leen en {@link ConfiguracionBD} (u otra clase de {@code config}).
 *
 * <p><b>Uso:</b>
 * <pre>
 *   Entorno entorno = Entorno.cargar();
 *   String url = entorno.obligatorio("MI_VARIABLE");
 * </pre>
 *
 * <p><b>Dónde está el archivo:</b> desde la carpeta de las clases (o desde las rutas que se
 * indiquen) se sube hasta la primera carpeta con {@code pom.xml}, {@code build.gradle} o
 * {@code build.gradle.kts}, y allí se lee {@code .env}. No se escribe ninguna ruta. Solo si
 * el proyecto se ejecuta fuera de su carpeta, la variable {@value #VARIABLE_RUTA} puede
 * indicar el archivo.
 *
 * <p><b>Prioridad</b> (la primera que tenga valor): propiedad de la JVM ({@code -DNOMBRE=...}),
 * archivo {@code .env}, variable de entorno del sistema. Un valor vacío cuenta como ausente.
 *
 * <p><b>Formato:</b> una línea {@code CLAVE=valor}; líneas vacías y que empiezan con
 * {@code #} se ignoran; se admite {@code export } al inicio y comillas simples o dobles
 * alrededor del valor. No hay comentarios al final de la línea (un {@code #} forma parte del
 * valor) ni expansión de variables.
 */
public final class Entorno {

    /** Nombre del archivo, en la raíz del proyecto. */
    public static final String ARCHIVO = ".env";
    /**
     * Variable opcional con la ruta del archivo, para ejecutar fuera de la carpeta del proyecto.
     * Nombre propio a propósito: un genérico como ENV_FILE ya lo usan otras herramientas
     * (p. ej. un -DENV_FILE en el servidor) y haría leer un archivo equivocado.
     */
    public static final String VARIABLE_RUTA = "ENTORNO_ARCHIVO";

    static final String OCULTO = "********";

    private static final List<String> MARCADORES = List.of("pom.xml", "build.gradle", "build.gradle.kts");
    private static final Pattern CLAVE = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern SECRETO = Pattern.compile("(?i)PASSWORD|PASSWD|SECRET|TOKEN|KEY|CLAVE");

    /** Error de configuración; su mensaje explica qué falta y cómo corregirlo. */
    public static final class ErrorEntorno extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        public ErrorEntorno(String mensaje) {
            super(mensaje);
        }
    }

    private final Map<String, String> delArchivo;
    private final Path archivo;
    private final boolean leido;
    private final boolean indicado;
    private final List<Path> inicios;
    private final Function<String, String> propiedades;
    private final Map<String, String> variablesSO;

    private Entorno(Map<String, String> delArchivo, Path archivo, boolean leido, boolean indicado, List<Path> inicios,
            Function<String, String> propiedades, Map<String, String> variablesSO) {
        this.delArchivo = delArchivo;
        this.archivo = archivo;
        this.leido = leido;
        this.indicado = indicado;
        this.inicios = inicios;
        this.propiedades = propiedades;
        this.variablesSO = variablesSO;
    }

    /**
     * Carga la configuración.
     *
     * @param inicios rutas desde las que buscar la raíz del proyecto, en orden de preferencia
     *                (opcional: siempre se añaden después la carpeta de las clases y la carpeta de trabajo)
     * @throws ErrorEntorno si {@value #VARIABLE_RUTA} apunta a un archivo inexistente o si el archivo no es válido
     */
    public static Entorno cargar(Path... inicios) {
        List<Path> rutas = new ArrayList<>(List.of(inicios));
        inicioDelCodigo().ifPresent(rutas::add);
        rutas.add(Paths.get("").toAbsolutePath());
        return cargar(rutas, System::getProperty, System.getenv());
    }

    static Entorno cargar(List<Path> inicios, Function<String, String> propiedades,
            Map<String, String> variablesSO) {
        Path archivo = rutaIndicada(propiedades, variablesSO);
        boolean indicado = archivo != null;
        if (indicado) {
            if (!Files.isRegularFile(archivo)) {
                throw new ErrorEntorno("La variable " + VARIABLE_RUTA + " apunta a «" + archivo
                        + "», que no existe.");
            }
        } else {
            archivo = inicios.stream()
                    .map(Entorno::raizDelProyecto)
                    .flatMap(Optional::stream)
                    .findFirst()
                    .map(raiz -> raiz.resolve(ARCHIVO))
                    .orElse(null);
        }
        Map<String, String> valores = Map.of();
        boolean leido = false;
        if (archivo != null && Files.isRegularFile(archivo)) {
            valores = analizar(leerLineas(archivo), archivo.toString());
            leido = true;
        }
        return new Entorno(valores, archivo, leido, indicado, List.copyOf(inicios), propiedades, variablesSO);
    }

    /** Valor de la variable, o vacío si no está definida (o está en blanco) en ninguna fuente. */
    public Optional<String> valor(String nombre) {
        String propiedad = propiedades.apply(nombre);
        if (hay(propiedad)) {
            return Optional.of(propiedad);
        }
        String delEnv = delArchivo.get(nombre);
        if (hay(delEnv)) {
            return Optional.of(delEnv);
        }
        String delSistema = variablesSO.get(nombre);
        return hay(delSistema) ? Optional.of(delSistema) : Optional.empty();
    }

    /** @throws ErrorEntorno con un mensaje claro si la variable falta o está vacía */
    public String obligatorio(String nombre) {
        return valor(nombre).orElseThrow(() -> new ErrorEntorno(mensajeFalta(nombre)));
    }

    /** De dónde sale el valor de una variable (para el registro de arranque). */
    public String origen(String nombre) {
        if (hay(propiedades.apply(nombre))) {
            return "propiedad de la JVM";
        }
        if (hay(delArchivo.get(nombre))) {
            return ".env";
        }
        return hay(variablesSO.get(nombre)) ? "variable de entorno" : "sin definir";
    }

    /** Ruta del {@code .env} leído, si se encontró y existe. */
    public Optional<Path> archivoLeido() {
        return leido ? Optional.of(archivo) : Optional.empty();
    }

    /**
     * Resumen seguro para el registro: nunca muestra el valor de claves cuyo nombre contenga
     * PASSWORD, PASSWD, SECRET, TOKEN, KEY o CLAVE.
     */
    public String describir(String... nombres) {
        StringBuilder texto = new StringBuilder("Configuración cargada. Archivo .env: ")
                .append(leido ? archivo + (indicado ? " (indicado por " + VARIABLE_RUTA + ")" : "") : "no se usó");
        for (String nombre : nombres) {
            String valor = valor(nombre).map(v -> SECRETO.matcher(nombre).find() ? OCULTO : v).orElse("(sin definir)");
            texto.append(" | ").append(nombre).append('=').append(valor).append(" [").append(origen(nombre)).append(']');
        }
        return texto.toString();
    }

    /** Primera carpeta, desde {@code inicio} hacia arriba, que contiene un archivo de proyecto. */
    public static Optional<Path> raizDelProyecto(Path inicio) {
        Path actual = inicio.toAbsolutePath().normalize();
        if (Files.isRegularFile(actual)) {
            actual = actual.getParent();
        }
        for (; actual != null; actual = actual.getParent()) {
            for (String marcador : MARCADORES) {
                if (Files.exists(actual.resolve(marcador))) {
                    return Optional.of(actual);
                }
            }
        }
        return Optional.empty();
    }

    /** Interpreta las líneas de un {@code .env}. */
    static Map<String, String> analizar(List<String> lineas, String origen) {
        Map<String, String> valores = new LinkedHashMap<>();
        for (int i = 0; i < lineas.size(); i++) {
            String linea = lineas.get(i);
            if (i == 0 && linea.startsWith("﻿")) {
                linea = linea.substring(1); // marca de orden de bytes que añaden algunos editores de Windows
            }
            String texto = linea.strip();
            if (texto.isEmpty() || texto.startsWith("#")) {
                continue;
            }
            if (texto.startsWith("export ")) {
                texto = texto.substring("export ".length()).stripLeading();
            }
            int igual = texto.indexOf('=');
            String clave = igual > 0 ? texto.substring(0, igual).strip() : "";
            if (!CLAVE.matcher(clave).matches()) {
                throw new ErrorEntorno("Línea " + (i + 1) + " de " + origen
                        + " no válida: se esperaba CLAVE=valor (la clave solo lleva letras, números y guion bajo).");
            }
            valores.put(clave, quitarComillas(texto.substring(igual + 1).strip()));
        }
        return valores;
    }

    private static String quitarComillas(String valor) {
        if (valor.length() >= 2) {
            char primero = valor.charAt(0);
            if ((primero == '"' || primero == '\'') && valor.charAt(valor.length() - 1) == primero) {
                return valor.substring(1, valor.length() - 1);
            }
        }
        return valor;
    }

    private static List<String> leerLineas(Path archivo) {
        try {
            return Files.readAllLines(archivo, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ErrorEntorno("No se pudo leer " + archivo + " (debe estar guardado como UTF-8): " + e.getMessage());
        }
    }

    private static Path rutaIndicada(Function<String, String> propiedades, Map<String, String> variablesSO) {
        String ruta = propiedades.apply(VARIABLE_RUTA);
        if (!hay(ruta)) {
            ruta = variablesSO.get(VARIABLE_RUTA);
        }
        return hay(ruta) ? Paths.get(ruta.strip()) : null;
    }

    /** Carpeta de las clases de esta misma clase (WEB-INF/classes, target/classes o su JAR). */
    private static Optional<Path> inicioDelCodigo() {
        try {
            URL url = Entorno.class.getResource(Entorno.class.getSimpleName() + ".class");
            if (url == null) {
                return Optional.empty();
            }
            String texto = url.toString();
            if (texto.startsWith("jar:")) {
                int corte = texto.indexOf('!');
                texto = texto.substring(4, corte < 0 ? texto.length() : corte);
            }
            URI uri = new URI(texto);
            return "file".equals(uri.getScheme()) ? Optional.of(Paths.get(uri)) : Optional.empty();
        } catch (URISyntaxException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private String mensajeFalta(String nombre) {
        StringBuilder mensaje = new StringBuilder("Falta la configuración «").append(nombre)
                .append("» (o está vacía).\n  Se buscó en: propiedad de la JVM (-D").append(nombre)
                .append("=...), archivo ").append(ARCHIVO).append(" y variables de entorno.\n  ");
        if (leido) {
            mensaje.append("Archivo ").append(ARCHIVO).append(" leído: ").append(archivo)
                    .append(indicado ? " (indicado por " + VARIABLE_RUTA + ")" : "")
                    .append(" (no define ").append(nombre).append(").");
        } else if (archivo != null) {
            mensaje.append("Archivo ").append(ARCHIVO).append(" esperado: ").append(archivo).append(" (no existe).");
        } else {
            mensaje.append("No se encontró la raíz del proyecto (una carpeta con pom.xml o build.gradle) subiendo desde: ")
                    .append(inicios).append(". Indique el archivo con la variable ").append(VARIABLE_RUTA).append('.');
        }
        return mensaje.append("\n  Solución: copie .env.example como ").append(ARCHIVO)
                .append(" en la raíz del proyecto y complete los valores.").toString();
    }

    private static boolean hay(String valor) {
        return valor != null && !valor.isBlank();
    }
}
