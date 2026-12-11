package com.preber.erpcommon.querydsl.autoconfigure;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.context.annotation.Bean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;

@AutoConfiguration(afterName = "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration") // EntityManagerFactory가 만들어진 뒤에 조건을 평가하도록 Hibernate 자동 구성 다음에 적용한다.
@ConditionalOnClass({JPAQueryFactory.class, EntityManagerFactory.class, SharedEntityManagerCreator.class}) // Querydsl 및 JPA 관련 클래스가 존재할 때만 적용
@ConditionalOnSingleCandidate(EntityManagerFactory.class) // EntityManagerFactory 후보가 하나일 때만 적용
public class ErpQuerydslAutoConfiguration {

    /**
     * 트랜잭션마다 실제 EntityManager로 위임하는 공유 프록시를 넘기므로 싱글톤으로 써도 된다.
     * 서비스가 JPAQueryFactory를 직접 정의하면 그쪽을 우선한다.
     */
    @Bean
    @ConditionalOnMissingBean // 서비스에서 직접 등록한 JPAQueryFactory가 없다면 자동 등록
    public JPAQueryFactory jpaQueryFactory(EntityManagerFactory entityManagerFactory) {
        return new JPAQueryFactory(SharedEntityManagerCreator.createSharedEntityManager(entityManagerFactory));
    }
}
