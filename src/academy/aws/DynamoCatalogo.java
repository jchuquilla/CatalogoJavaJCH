package academy.aws;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;

final class DynamoCatalogo {
    private static DynamoDbClient cliente;

    private DynamoCatalogo() {}

    static Producto consultar(String id) {
        return ejecutar(() -> {
            var respuesta = cliente().getItem(solicitud -> solicitud.tableName(CatalogoHandler.TABLA_DYNAMODB)
                .key(clave(id)).consistentRead(true));
            return respuesta.hasItem() ? producto(respuesta.item()) : null;
        });
    }

    static List<Producto> listar() {
        return ejecutar(() -> cliente().scanPaginator(solicitud -> solicitud.tableName(CatalogoHandler.TABLA_DYNAMODB)
            .consistentRead(true)).items().stream().map(DynamoCatalogo::producto).toList());
    }

    static boolean guardar(String id, String nombre, String precio, boolean crear) {
        return ejecutar(() -> {
            try {
                cliente().putItem(solicitud -> solicitud.tableName(CatalogoHandler.TABLA_DYNAMODB)
                    .item(Map.of("id", AttributeValue.fromS(id),
                                 "nombre", AttributeValue.fromS(nombre),
                                 "precio", AttributeValue.fromN(precio)))
                    .conditionExpression(crear ? "attribute_not_exists(id)" : "attribute_exists(id)"));
                return true;
            } catch (ConditionalCheckFailedException excepcion) {
                return false;
            }
        });
    }

    private static synchronized DynamoDbClient cliente() {
        if (cliente == null) {
            cliente = DynamoDbClient.builder()
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build();
        }
        return cliente;
    }

    private static Map<String, AttributeValue> clave(String id) {
        return Map.of("id", AttributeValue.fromS(id));
    }

    private static Producto producto(Map<String, AttributeValue> item) {
        return new Producto(item.get("id").s(), item.get("nombre").s(), item.get("precio").n());
    }

    private static <T> T ejecutar(Supplier<T> operacion) {
        try {
            return operacion.get();
        } catch (SdkException excepcion) {
            throw new NoDisponible(excepcion);
        }
    }

    record Producto(String id, String nombre, String precio) {}

    static final class NoDisponible extends RuntimeException {
        private static final long serialVersionUID = 1L;

        NoDisponible(Throwable causa) {
            super(causa);
        }
    }
}