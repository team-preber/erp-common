# erp-common-redis

[Redis 구현 규약(Notion)](https://app.notion.com/p/hyunje/Redis-43d1e1ec7daf801fa9cceccb28cd5d7c)에 맞춘 Spring Boot 4.2 공통 모듈.

## 적용

배포된 신규 erp-common 버전부터 Redis가 필요한 서비스에만 의존성을 추가한다. 아직 기존 서비스의 공통 모듈 버전을 변경하지 않는다.

```kotlin
implementation("com.preber:erp-common-redis:$erpCommonVersion")
```

공통 모듈의 `erp-redis-defaults.properties`에서 연결 설정을 불러온다. 기본값은 localhost:6379, DB 0, 연결 및 명령 timeout 2초, TLS 비활성이다.
로컬 개발은 워크스페이스 루트에서 `docker compose up -d redis`를 실행하면 된다.
운영에서는 `REDIS_HOST`, `REDIS_PORT`, `REDIS_SSL=true`, 필요한 `REDIS_USERNAME`과 `REDIS_PASSWORD`를 주입한다. 서비스별 설정이 필요하면 `spring.data.redis`로 재정의할 수 있다.
인증 정보는 Kubernetes Secret 등을 사용하고 Git에 저장하지 않는다. ElastiCache 단일 Primary Endpoint, Cluster Mode Disabled, DB 0, noeviction을 전제로 한다.

## 캐시

캐시를 쓰는 서비스에서만 `spring.cache.type: redis`와 `@EnableCaching`을 설정하고 캐시명, DTO 타입, TTL을 등록한다.

```java
@Configuration(proxyBeanMethods = false)
@EnableCaching
public class ItemCacheConfig {

    @Bean
    RedisCacheManagerBuilderCustomizer itemCacheCustomizer(ErpCacheConfigurationFactory factory) {
        return builder -> builder.withCacheConfiguration(
                "item-detail", factory.create(ItemDetailResponse.class, Duration.ofMinutes(10)));
    }
}
```

- Key: `erp-item:cache:item-detail::1` (서비스명은 spring.application.name).
- 등록된 캐시만 사용하며 캐시별 TTL은 필수다. `spring.cache.cache-names`로 중복 등록하지 않는다.
- DTO 타입을 지정한 Jackson 3 JSON 직렬화를 사용한다. 제네릭 DTO는 JavaType으로 지정할 수 있다.
- 트랜잭션 커밋 시 일반 캐시 변경을 반영한다. 캐시와 DB의 원자성이나 장애 fallback은 보장하지 않는다.

## 분산 락

```yaml
erp:
  redis:
    lock:
      enabled: true
```

```java
@DistributedLock(key = "'erp-inventory:lock:stock:' + #warehouseId + ':' + #itemId", waitTime = 3)
@Transactional
public StockResponse adjust(Long warehouseId, Long itemId, StockAdjustRequest request) { ... }
```

메서드의 일부만 잠그거나 어노테이션을 쓰기 어려우면 같은 동작을 직접 호출한다.

```java
return distributedLockExecutor.execute("erp-inventory:lock:stock:" + warehouseId + ":" + itemId,
        Duration.ofSeconds(3), () -> stockService.adjust(command));
```

- `@DistributedLock`은 다른 빈에서 호출할 때만 동작한다. 같은 클래스 안에서 호출하면 락 없이 실행되므로, 실제 Redis로 대기를 확인하는 테스트를 둔다.
- 같은 메서드의 `@Transactional`은 락 안에서 시작하고 커밋한 뒤 락을 푼다. 이미 열린 트랜잭션 안에서 호출하면 락이 커밋보다 먼저 풀리므로 IllegalStateException을 던진다.
- 비활성화가 기본값이다. 활성화할 때만 RedissonClient를 생성하고 종료 시 shutdown한다.
- Lettuce의 연결 정보와 timeout을 재사용한다. Redisson은 코어 라이브러리를 사용하며 URL, Cluster, Sentinel, Master/Replica, 커스텀 SSL Bundle 구성은 지원하지 않는다.
- 락 대기 시간은 호출자가 지정하며 leaseTime을 생략하여 30초 Watchdog을 사용한다.
- 트랜잭션 밖에서 락을 획득하고 별도 Bean의 트랜잭션 메서드를 호출해 커밋 이후 락을 해제해야 한다.
- 대기 시간 안에 락을 얻지 못하면 LockTimeoutException, Redis 오류나 대기 중단이면 상위 타입인 LockAcquisitionException을 던진다. 해제 실패는 기록하고 업무 결과를 유지한다.
- erp-common-web을 쓰는 서비스에서는 LockExceptionHandler가 두 예외를 409 `LOCK_CONFLICT`와 503 `LOCK_UNAVAILABLE`로 응답하고, 요청 정보와 락 키를 로그에 남긴다. 재시도나 전용 오류 코드가 필요한 곳에서만 LockTimeoutException, LockAcquisitionException 순서로 직접 잡는다. Kafka 컨슈머나 스케줄러에는 적용되지 않는다.
- 재고 등의 DB 정합성 보장은 기존 DB 락 및 제약조건을 유지한다.

## 일반 Redis 및 인증

Boot가 자동 구성하는 StringRedisTemplate을 사용한다. 인증의 기존 Refresh Token 저장 및 Rotation 로직은 이 모듈에서 변경하지 않는다.
새 Redis 기반 인증을 도입할 때는 실제 인증 소유 서비스인 erp-user에서 정책을 구현한다.
Redis 키는 `{service}:{purpose}:{resource}:{identifier}` 형식으로 소유 서비스명을 사용한다.

## 검증

```bash
./gradlew :erp-common-redis:test
```

단위 테스트 및 ApplicationContextRunner 테스트는 Docker 없이 실행할 수 있다.
실제 Redis 테스트에는 erp-common-test-support의 `@EnableRedisTestContainer`를 사용한다.
