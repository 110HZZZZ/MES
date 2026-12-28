package com.mes.app.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.mes.fsm.core.DefaultLotStateMachine;
import com.mes.fsm.core.LotStateMachine;
import com.mes.fsm.entity.Lot;
import com.mes.fsm.mapper.LotMapper;
import com.mes.modeling.reference.RouteReferenceChecker;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 装配层：MP 拦截器 + 状态机 Bean + 跨模块引用检查。业务模块保持无 Spring 装配逻辑。
 */
@Configuration
public class AppConfiguration {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        // 乐观锁插件（NFR-01 最终防线）
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        return interceptor;
    }

    @Bean
    public LotStateMachine lotStateMachine() {
        return new DefaultLotStateMachine();
    }

    @Bean
    public TransactionTemplate transactionTemplate(
            org.springframework.transaction.PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }

    /**
     * 路线引用检查（DIP）：mes-modeling 不依赖 fsm 模块，在此用 LotMapper 实现。
     */
    @Bean
    public RouteReferenceChecker routeReferenceChecker(LotMapper lotMapper) {
        return (routeId, version) -> lotMapper.selectCount(new LambdaQueryWrapper<Lot>()
                .eq(Lot::getRouteId, routeId)
                .eq(Lot::getRouteVersion, version)) > 0;
    }
}
