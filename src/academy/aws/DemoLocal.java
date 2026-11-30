package academy.aws;

import java.util.Map;

public final class DemoLocal {
    private static final String ID_PRODUCTO_PRUEBA = "40";

    public static void main(String[] args) {
        var handler = new CatalogoHandler();
        if (args.length == 0) {
            probarFlujoProducto(handler);
            return;
        }

        for (String id : args) {
            var evento = Map.<String, Object>of(
                "routeKey", "GET /productos/{id}",
                "pathParameters", Map.of("id", id)
            );
            var respuesta = handler.handleRequest(evento);
            imprimirRespuesta("GET /productos/" + id, respuesta);
        }
    }

    private static void probarFlujoProducto(CatalogoHandler handler) {
        String id = ID_PRODUCTO_PRUEBA;
        String cuerpoCreacion = "{\"id\":" + id
            + ",\"nombre\":\"Monitor\",\"precio\":180}";
        var eventoCreacion = Map.<String, Object>of(
            "httpMethod", "POST",
            "body", cuerpoCreacion
        );

        var creado = handler.handleRequest(eventoCreacion);
        imprimirRespuesta("POST /productos", creado);
        verificarEstado(creado, 201);

        var duplicado = handler.handleRequest(eventoCreacion);
        imprimirRespuesta("POST /productos (duplicado)", duplicado);
        verificarEstado(duplicado, 409);

        var eventoActualizacion = Map.<String, Object>of(
            "httpMethod", "PUT",
            "pathParameters", Map.of("id", id),
            "body", "{\"nombre\":\"Producto actualizado\",\"precio\":15}"
        );
        var actualizado = handler.handleRequest(eventoActualizacion);
        imprimirRespuesta("PUT /productos/" + id, actualizado);
        verificarEstado(actualizado, 200);

        var eventoConsulta = Map.<String, Object>of(
            "httpMethod", "GET",
            "pathParameters", Map.of("id", id)
        );
        var consultado = handler.handleRequest(eventoConsulta);
        imprimirRespuesta("GET /productos/" + id, consultado);
        verificarEstado(consultado, 200);
        if (!actualizado.get("body").equals(consultado.get("body"))) {
            throw new IllegalStateException("El GET no devolvió el producto actualizado");
        }
    }

    private static void imprimirRespuesta(String solicitud, Map<String, Object> respuesta) {
        System.out.printf("%s → HTTP %s%n%s%n%n",
            solicitud, respuesta.get("statusCode"), respuesta.get("body"));
    }

    private static void verificarEstado(Map<String, Object> respuesta, int esperado) {
        if (!respuesta.get("statusCode").equals(esperado)) {
            throw new IllegalStateException(
                "Se esperaba HTTP " + esperado + " pero se recibió "
                    + respuesta.get("statusCode") + ": " + respuesta.get("body")
            );
        }
    }
}
