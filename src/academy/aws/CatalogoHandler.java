package academy.aws;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CatalogoHandler {
    private static final Map<String, String> PRODUCTOS = Map.of(
        "1", """
            {"id":1,"nombre":"Teclado","precio":25}
            """.strip(),
        "2", """
            {"id":2,"nombre":"Mouse","precio":15}
            """.strip(),
        "3", """
            {"id":3,"nombre":"Audífonos","precio":35}
            """.strip()
    );
    private static final Path ARCHIVO_PRODUCTOS = obtenerArchivoProductos();

    public Map<String, Object> handleRequest(Map<String, Object> evento) {
        String metodo = leerMetodo(evento);
        if ("POST".equals(metodo)) {
            return agregarProducto(evento);
        }
        if (!"GET".equals(metodo)) {
            return respuesta(405, """
                {"error":"Método no permitido"}
                """.strip());
        }

        // API Gateway coloca {id} en pathParameters; la consola conserva
        // eventos simples y puede enviar el ID en queryStringParameters.
        String id = leerId(evento, "pathParameters");
        if (id == null) {
            id = leerId(evento, "queryStringParameters");
        }

        if (id == null || !id.matches("[0-9]{1,10}")) {
            return respuesta(400, """
                {"error":"El ID debe contener de 1 a 10 dígitos"}
                """.strip());
        }

        try {
            String producto = buscarProducto(id);
            if (producto == null) {
                return respuesta(404, """
                    {"error":"Producto no encontrado"}
                    """.strip());
            }
            return respuesta(200, producto);
        } catch (IOException e) {
            return respuesta(500, """
                {"error":"No se pudieron leer los productos guardados"}
                """.strip());
        }
    }

    private static Map<String, Object> agregarProducto(Map<String, Object> evento) {
        String cuerpo = leerCuerpo(evento);
        if (cuerpo == null) {
            return respuesta(400, """
                {"error":"El cuerpo debe incluir id, nombre y precio"}
                """.strip());
        }

        String id = leerCampoNumero(cuerpo, "id");
        if (id == null) {
            id = leerCampoString(cuerpo, "id");
        }
        String nombre = leerCampoString(cuerpo, "nombre");
        String precio = leerCampoNumero(cuerpo, "precio");
        if (id == null || !id.matches("[0-9]{1,10}")
            || nombre == null || nombre.isBlank() || contieneControl(nombre)
            || precio == null || !esPrecioValido(precio)) {
            return respuesta(400, """
                {"error":"Se requiere un id de 1 a 10 dígitos, un nombre válido y un precio mayor que cero"}
                """.strip());
        }

        try {
            if (buscarProducto(id) != null) {
                return respuesta(409, """
                    {"error":"Ya existe un producto con ese ID"}
                    """.strip());
            }

            String registro = id + "\t" + precio + "\t" + nombre + System.lineSeparator();
            Path directorio = ARCHIVO_PRODUCTOS.getParent();
            if (directorio != null) {
                Files.createDirectories(directorio);
            }
            Files.writeString(
                ARCHIVO_PRODUCTOS,
                registro,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
            );
            return respuesta(201, crearJsonProducto(id, nombre, precio));
        } catch (IOException e) {
            return respuesta(500, """
                {"error":"No se pudo guardar el producto"}
                """.strip());
        }
    }

    private static String buscarProducto(String id) throws IOException {
        String producto = PRODUCTOS.get(id);
        if (producto != null) {
            return producto;
        }
        if (!Files.exists(ARCHIVO_PRODUCTOS)) {
            return null;
        }

        for (String linea : Files.readAllLines(ARCHIVO_PRODUCTOS, StandardCharsets.UTF_8)) {
            String[] campos = linea.split("\t", -1);
            if (campos.length != 3) {
                throw new IOException("Registro de producto inválido");
            }
            if (id.equals(campos[0])) {
                return crearJsonProducto(campos[0], campos[2], campos[1]);
            }
        }
        return null;
    }

    private static String leerMetodo(Map<String, Object> evento) {
        if (evento == null) {
            return "GET";
        }
        Object contexto = evento.get("requestContext");
        if (contexto instanceof Map<?, ?> datosHttp
            && datosHttp.get("http") instanceof Map<?, ?> http
            && http.get("method") instanceof String metodo) {
            return metodo.toUpperCase(Locale.ROOT);
        }
        Object metodo = evento.get("httpMethod");
        if (!(metodo instanceof String)) {
            metodo = evento.get("method");
        }
        return metodo instanceof String valor ? valor.toUpperCase(Locale.ROOT) : "GET";
    }

    private static String leerCuerpo(Map<String, Object> evento) {
        if (evento == null || !(evento.get("body") instanceof String cuerpo)) {
            return null;
        }
        if (Boolean.TRUE.equals(evento.get("isBase64Encoded"))) {
            try {
                return new String(Base64.getDecoder().decode(cuerpo), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        return cuerpo;
    }

    private static String leerCampoString(String json, String nombre) {
        Pattern patron = Pattern.compile(
            "\"" + Pattern.quote(nombre) + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\""
        );
        Matcher matcher = patron.matcher(json);
        return matcher.find() ? desescaparJson(matcher.group(1)) : null;
    }

    private static String leerCampoNumero(String json, String nombre) {
        Pattern patron = Pattern.compile(
            "\"" + Pattern.quote(nombre)
                + "\"\\s*:\\s*(-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?)"
        );
        Matcher matcher = patron.matcher(json);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String desescaparJson(String valor) {
        StringBuilder resultado = new StringBuilder();
        for (int i = 0; i < valor.length(); i++) {
            char caracter = valor.charAt(i);
            if (caracter != '\\') {
                resultado.append(caracter);
                continue;
            }
            if (++i >= valor.length()) {
                return null;
            }
            char escape = valor.charAt(i);
            switch (escape) {
                case '"', '\\', '/' -> resultado.append(escape);
                case 'b' -> resultado.append('\b');
                case 'f' -> resultado.append('\f');
                case 'n' -> resultado.append('\n');
                case 'r' -> resultado.append('\r');
                case 't' -> resultado.append('\t');
                case 'u' -> {
                    if (i + 4 >= valor.length()) {
                        return null;
                    }
                    try {
                        resultado.append((char) Integer.parseInt(valor.substring(i + 1, i + 5), 16));
                    } catch (NumberFormatException e) {
                        return null;
                    }
                    i += 4;
                }
                default -> {
                    return null;
                }
            }
        }
        return resultado.toString();
    }

    private static boolean esPrecioValido(String precio) {
        try {
            return new BigDecimal(precio).compareTo(BigDecimal.ZERO) > 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean contieneControl(String texto) {
        return texto.chars().anyMatch(Character::isISOControl);
    }

    private static String crearJsonProducto(String id, String nombre, String precio) {
        return "{\"id\":" + id + ",\"nombre\":\"" + escaparJson(nombre)
            + "\",\"precio\":" + precio + "}";
    }

    private static String escaparJson(String texto) {
        StringBuilder resultado = new StringBuilder();
        for (char caracter : texto.toCharArray()) {
            switch (caracter) {
                case '"' -> resultado.append("\\\"");
                case '\\' -> resultado.append("\\\\");
                default -> resultado.append(caracter);
            }
        }
        return resultado.toString();
    }

    private static Path obtenerArchivoProductos() {
        String configurado = System.getenv("CATALOGO_PRODUCTOS_FILE");
        if (configurado != null && !configurado.isBlank()) {
            return Path.of(configurado);
        }
        if (System.getenv("AWS_LAMBDA_FUNCTION_NAME") != null) {
            return Path.of(System.getProperty("java.io.tmpdir"), "productos.txt");
        }
        return Path.of("productos.txt");
    }

    private static String leerId(Map<String, Object> evento, String nombreParametros) {
        if (evento == null || !(evento.get(nombreParametros) instanceof Map<?, ?> parametros)) {
            return null;
        }

        Object valor = parametros.get("id");
        return valor instanceof String id && !id.isEmpty() ? id : null;
    }

    private static Map<String, Object> respuesta(int estado, String cuerpo) {
        // En una integración proxy, body contiene el JSON en forma de texto.
        return Map.of(
            "statusCode", estado,
            "headers", Map.of("Content-Type", "application/json; charset=utf-8"),
            "isBase64Encoded", false,
            "body", cuerpo
        );
    }
}
