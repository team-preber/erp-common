package com.preber.erpcommon.querydsl.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ErpQuerydslAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ErpQuerydslAutoConfiguration.class));

    @Test
    @DisplayName("EntityManagerFactory가 있으면 JPAQueryFactory를 등록한다")
    void registerWithEntityManagerFactory() {
        runner.withBean(EntityManagerFactory.class, () -> mock(EntityManagerFactory.class))
                .run(context -> assertThat(context).hasSingleBean(JPAQueryFactory.class));
    }

    @Test
    @DisplayName("서비스가 JPAQueryFactory를 직접 정의하면 공통 설정은 물러난다")
    void backOffWhenServiceDefinesBean() {
        JPAQueryFactory custom = new JPAQueryFactory(mock(EntityManager.class));

        runner.withBean(EntityManagerFactory.class, () -> mock(EntityManagerFactory.class))
                .withBean(JPAQueryFactory.class, () -> custom)
                .run(context -> {
                    assertThat(context).hasSingleBean(JPAQueryFactory.class);
                    assertThat(context.getBean(JPAQueryFactory.class)).isSameAs(custom);
                });
    }

    @Test
    @DisplayName("EntityManagerFactory가 없으면 등록하지 않는다")
    void notAppliedWithoutEntityManagerFactory() {
        runner.run(context -> assertThat(context).doesNotHaveBean(JPAQueryFactory.class));
    }

    @Test
    @DisplayName("EntityManagerFactory가 여러 개여도 @Primary가 있으면 등록한다")
    void registerWithPrimaryEntityManagerFactory() {
        runner.withBean("mainEntityManagerFactory", EntityManagerFactory.class,
                        () -> mock(EntityManagerFactory.class), definition -> definition.setPrimary(true))
                .withBean("legacyEntityManagerFactory", EntityManagerFactory.class, () -> mock(EntityManagerFactory.class))
                .run(context -> assertThat(context).hasSingleBean(JPAQueryFactory.class));
    }

    @Test
    @DisplayName("EntityManagerFactory가 여러 개이고 @Primary가 없으면 등록하지 않는다")
    void notAppliedWithMultipleEntityManagerFactoriesWithoutPrimary() {
        runner.withBean("mainEntityManagerFactory", EntityManagerFactory.class, () -> mock(EntityManagerFactory.class))
                .withBean("legacyEntityManagerFactory", EntityManagerFactory.class, () -> mock(EntityManagerFactory.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(JPAQueryFactory.class);
                });
    }

    @Test
    @DisplayName("JPA가 클래스패스에 없으면 적용되지 않는다")
    void notAppliedWithoutJpa() {
        runner.withClassLoader(new FilteredClassLoader(EntityManagerFactory.class))
                .run(context -> assertThat(context).doesNotHaveBean(JPAQueryFactory.class));
    }
}
