package com.mes.modeling.reference;

/**
 * 路线引用检查（DIP）：mes-modeling 不依赖 lot 模块，
 * 由装配层（mes-app）提供实现——查询是否存在 Lot 引用该 (route_id, version)。
 */
@FunctionalInterface
public interface RouteReferenceChecker {

    boolean isReferencedByLot(Long routeId, Integer version);
}
