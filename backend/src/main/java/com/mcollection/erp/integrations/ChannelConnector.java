package com.mcollection.erp.integrations;

import java.util.Map;
import java.util.Set;

/**
 * Connector SPI (CONNECTOR-CONTRACT.md). Every channel type implements this.
 * Operations a platform does not support MUST return
 * ConnectorResult.unsupported(...) — never a fabricated success.
 * Implementations own their own authentication, rate limits, pagination,
 * retries and payload mapping; platform-specific logic never leaks into
 * core sales/inventory services.
 */
public interface ChannelConnector {

    /** Capabilities this connector actually implements. */
    Set<String> capabilities();

    String channelType();

    ConnectorResult authenticate(SalesChannel channel, String credential);

    ConnectorResult testConnection(SalesChannel channel, String credential);

    default ConnectorResult fetchProducts(SalesChannel channel, String credential, Map<String, Object> params) {
        return ConnectorResult.unsupported("fetchProducts", channelType());
    }

    default ConnectorResult publishProduct(SalesChannel channel, String credential, Map<String, Object> listing) {
        return ConnectorResult.unsupported("publishProduct", channelType());
    }

    default ConnectorResult updateProduct(SalesChannel channel, String credential, Map<String, Object> listing) {
        return ConnectorResult.unsupported("updateProduct", channelType());
    }

    default ConnectorResult fetchInventory(SalesChannel channel, String credential, Map<String, Object> params) {
        return ConnectorResult.unsupported("fetchInventory", channelType());
    }

    default ConnectorResult updateInventory(SalesChannel channel, String credential,
                                            String externalSku, int quantity) {
        return ConnectorResult.unsupported("updateInventory", channelType());
    }

    default ConnectorResult fetchOrders(SalesChannel channel, String credential, Map<String, Object> params) {
        return ConnectorResult.unsupported("fetchOrders", channelType());
    }

    default ConnectorResult fetchOrderDetails(SalesChannel channel, String credential, String externalOrderId) {
        return ConnectorResult.unsupported("fetchOrderDetails", channelType());
    }

    default ConnectorResult acknowledgeOrder(SalesChannel channel, String credential, String externalOrderId) {
        return ConnectorResult.unsupported("acknowledgeOrder", channelType());
    }

    default ConnectorResult updateOrderStatus(SalesChannel channel, String credential,
                                              String externalOrderId, String status) {
        return ConnectorResult.unsupported("updateOrderStatus", channelType());
    }

    default ConnectorResult fetchPayments(SalesChannel channel, String credential, Map<String, Object> params) {
        return ConnectorResult.unsupported("fetchPayments", channelType());
    }

    default ConnectorResult fetchReturns(SalesChannel channel, String credential, Map<String, Object> params) {
        return ConnectorResult.unsupported("fetchReturns", channelType());
    }

    default ConnectorResult updateShipment(SalesChannel channel, String credential,
                                           String externalOrderId, Map<String, Object> shipment) {
        return ConnectorResult.unsupported("updateShipment", channelType());
    }

    default ConnectorResult processWebhook(SalesChannel channel, String credential,
                                           String eventType, Map<String, Object> payload) {
        return ConnectorResult.unsupported("processWebhook", channelType());
    }

    /** Normalized connector outcome. */
    record ConnectorResult(Status status, String operation, String message, Map<String, Object> data) {

        public enum Status { SUCCESS, UNSUPPORTED, FAILED }

        public static ConnectorResult success(String op, String message, Map<String, Object> data) {
            return new ConnectorResult(Status.SUCCESS, op, message, data);
        }

        public static ConnectorResult success(String op, String message) {
            return new ConnectorResult(Status.SUCCESS, op, message, Map.of());
        }

        public static ConnectorResult unsupported(String op, String channelType) {
            return new ConnectorResult(Status.UNSUPPORTED, op,
                    channelType + " does not support " + op + " via its official API in this connector",
                    Map.of());
        }

        public static ConnectorResult failed(String op, String message) {
            return new ConnectorResult(Status.FAILED, op, message, Map.of());
        }

        public boolean isSuccess() { return status == Status.SUCCESS; }
    }
}
