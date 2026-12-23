# erp-common

ERP 서비스들이 함께 쓰는 공통 라이브러리다. GitHub Packages(`https://maven.pkg.github.com/team-preber/erp-common`)에 배포하고, 각 서비스는 같은 버전(`erpCommonVersion`)으로 가져다 쓴다.

## erp-common-kafka

서비스 간 이벤트와 명령을 Kafka로 주고받을 때 쓰는 공통 설정, 메시지 형식(`EventEnvelope`), 발행기(`ErpKafkaPublisher`)를 제공한다.

```kotlin
dependencies {
    implementation("com.preber:erp-common-kafka:$erpCommonVersion")
}
```

### 기본 설정

모듈을 추가하면 자동 설정이 아래 값을 기본으로 넣는다. 서비스의 `application.yml` 값이 항상 우선한다.

| 항목 | 기본값 | 이유 |
| --- | --- | --- |
| 키, 값 직렬화 | 키 `String`, 값 `byte[]` | 값은 JSON 바이트로 보내고 리스너 파라미터 타입으로 변환한다. 타입 헤더(`__TypeId__`)를 쓰지 않아 서비스끼리 클래스 이름에 묶이지 않는다 |
| Producer | `acks=all`, `enable.idempotence=true`, `max.block.ms=10000` | 브로커 재전송으로 같은 메시지가 두 번 기록되지 않게 한다. 브로커에 연결할 수 없으면 `send` 호출은 최대 10초만 막히고, 전송 결과는 늦어도 25초 안에 정해진다 |
| Consumer | 자동 커밋 끔, `auto-offset-reset=earliest` | 리스너가 정상 처리한 뒤에만 오프셋을 커밋한다 |
| Listener | `ack-mode=record` | 레코드 하나를 처리할 때마다 커밋한다 |
| 재시도 | 1초부터 두 배씩, 최대 10초 간격으로 5번 (`erp.kafka.retry.interval-ms`, `max-interval-ms`, `max-retries`) | 약 25초 동안 재시도해도 실패하면 `{토픽}-dlt`로 원본 바이트를 보낸다. JSON 변환 실패는 재시도하지 않고 바로 보낸다. 간격은 20% 안에서 흔든다. 업무에 맞지 않으면 서비스의 `application.yaml`에서 바꾼다 |

- JSON 변환에 실패한 메시지는 리스너를 실행하지 않고 DLT로 보낸다.
- 공통 설정을 끄려면 `erp.kafka.enabled=false`를 쓴다. Spring Boot 기본 Kafka 빈은 그대로 남는다.
- Kafka 트랜잭션(`spring.kafka.producer.transaction-id-prefix`)을 쓰면 공통 재시도와 DLT 처리를 넣지 않는다. 실패 처리는 그 서비스가 정한다. `erp-common-outbox`의 발행은 Kafka 트랜잭션을 지원하지 않아 함께 켜면 기동에 실패한다.
- DLT 토픽의 파티션이 원본보다 적으면 Kafka가 파티션을 고른다. 같은 파티션 번호를 유지하려면 원본 이상으로 만든다.

### 메시지 형식: EventEnvelope

모든 메시지는 `EventEnvelope<T>`로 감싼다. 업무 데이터는 `payload`에 넣고, 추적과 중복 처리에 쓰는 정보는 바깥에 둔다.

```json
{
  "eventId": "550e8400-e29b-41d4-a716-446655440000",
  "eventType": "ItemUpdated",
  "eventVersion": 1,
  "messageType": "EVENT",
  "aggregateType": "Item",
  "aggregateId": 1001,
  "aggregateVersion": 3,
  "occurredAt": "2026-12-22T11:00:00+09:00",
  "payload": {
    "itemId": 1001,
    "itemName": "엔진 오일 필터",
    "safetyQuantity": 100,
    "active": true
  }
}
```

| 필드 | 필수 | 설명 |
| --- | --- | --- |
| `eventId` | O | 메시지 하나의 UUID. 같은 메시지를 다시 보낼 때도 같은 값을 쓴다. 소비자는 이 값으로 중복을 거른다 |
| `eventType` | O | 무슨 일인지 (`ItemUpdated`). 이름 규칙은 아래를 따른다 |
| `eventVersion` | O | payload 구조의 버전. 1부터 시작하고, 소비자가 읽지 못하게 바꿀 때만 올린다 |
| `messageType` | O | `EVENT`(일어난 일 알림) 또는 `COMMAND`(다른 서비스에 작업 요청) |
| `aggregateType`, `aggregateId` | O | 이벤트의 대상 (`Item`, 1001). 둘을 합친 `Item:1001`이 Kafka 키가 된다 |
| `aggregateVersion` | | 대상의 변경 버전 (예: JPA `@Version`). 소비자가 오래된 이벤트를 버릴 때 쓴다 |
| `occurredAt` | O | 일이 일어난 시각. 서울 시각(+09:00) ISO-8601 문자열. 생성 메서드에 `Instant`를 넘기면 서울 시각으로 바꿔 담는다 |
| `correlationId` | 명령은 O | 하나의 업무 흐름(Saga)을 묶는 UUID. Orchestrator의 Saga ID를 그대로 쓴다. 결과 이벤트도 같은 값을 쓴다 |
| `causationId` | | 이 메시지를 만든 직전 메시지의 `eventId` |
| `payload` | O | 업무 데이터. 타입은 보내는 서비스가 정한다 |

- 필수 값이 없거나 이름 규칙에 맞지 않으면 `EventEnvelope`를 만들 때 `IllegalArgumentException`이 난다.
- 값이 없는 선택 필드(`aggregateVersion`, `correlationId`, `causationId`)는 JSON에 쓰지 않는다. 소비자는 null로 읽는다.
- 소비자는 모르는 필드를 무시한다. 필드를 더하는 변경은 `eventVersion`을 올리지 않아도 된다.

### 발행

```java
private final ErpKafkaPublisher publisher;

public void publishItemUpdated(Item item) {
    EventEnvelope<ItemUpdatedPayload> envelope = EventEnvelope.event(
            "ItemUpdated", 1, "Item", item.getId(), item.getVersion(),
            ItemUpdatedPayload.from(item), clock.instant());
    publisher.publish("erp.item.events", envelope);
}
```

- Kafka 키는 `{aggregateType}:{aggregateId}`(예: `PurchaseOrder:15`)다. PO와 SO처럼 종류가 다른 대상은 ID가 같아도 키가 겹치지 않는다. 같은 대상의 메시지는 같은 파티션에 들어가 그 안에서 순서가 유지된다.
- 헤더 `erp-event-id`, `erp-event-type`에 `eventId`와 `eventType`을 함께 넣는다. 본문을 읽지 않고 거르거나 로그를 남길 때 쓴다.
- `publish`는 브로커 응답을 기다리는 `CompletableFuture`를 돌려준다. DB 변경과 함께 보내는 메시지는 직접 발행하지 말고 아래 `erp-common-outbox`로 저장한다.
- 명령은 `EventEnvelope.command(...)`로 만들고 `correlationId`에 Saga ID를 넣는다. 명령 토픽은 명령을 받는 서비스의 토픽이다.

```java
// Procurement: PO 입고 Saga 시작
UUID sagaId = receivingSaga.start(order);   // saga_instances.saga_id
EventEnvelope<InboundRequestedPayload> command = EventEnvelope.command(
        "InboundRequested", 1, "PurchaseOrder", order.getId(),
        InboundRequestedPayload.from(order), clock.instant(), sagaId, null);
publisher.publish("erp.inventory.commands", command);
```

### 명령의 결과 보내기 (Saga)

명령을 처리한 서비스는 `EventEnvelope.replyTo(명령, ...)`로 결과 이벤트를 만든다.

- 명령의 `aggregateType`, `aggregateId`, `correlationId`를 그대로 이어받는다.
- `causationId`는 명령의 `eventId`, `messageType`은 `EVENT`다. 명령이 아닌 메시지에는 만들 수 없다.
- 결과는 명령을 보낸 서비스의 답장 토픽(`erp.{서비스}.replies`)으로 보낸다. Orchestrator는 `correlationId`로 자기 Saga를 찾는다.

SO 출고도 PO 입고와 같은 방식이다. Sales가 Orchestrator, Inventory가 참여자다.

```java
// Sales: SO 승인(출고) Saga 시작
EventEnvelope<OutboundRequestedPayload> command = EventEnvelope.command(
        "OutboundRequested", 1, "SalesOrder", order.getId(),
        OutboundRequestedPayload.from(order), clock.instant(), sagaId, null);
publisher.publish("erp.inventory.commands", command);

// Inventory: 재고 차감 후 결과
EventEnvelope<OutboundCompletedPayload> reply = EventEnvelope.replyTo(
        command, "OutboundCompleted", 1, OutboundCompletedPayload.of(movements), clock.instant());
publisher.publish("erp.sales.replies", reply);
```

| 단계 | 서비스 | 메시지 | 토픽 |
| --- | --- | --- | --- |
| 1 | Sales | COMMAND `OutboundRequested` (correlationId = Saga ID) | `erp.inventory.commands` |
| 2 | Inventory | EVENT `OutboundCompleted` 또는 `OutboundFailed` (`replyTo`) | `erp.sales.replies` |
| 3 | Sales | correlationId로 Saga를 찾아 SO 승인 완료 또는 복구 | |

- `erp.inventory.commands`에는 PO 입고와 SO 출고 명령이 함께 들어온다. Inventory는 `aggregateType`과 `eventType`으로 나눈다.
- Inventory는 명령의 `aggregateType`으로 답장 토픽을 고른다. `PurchaseOrder`는 `erp.procurement.replies`, `SalesOrder`는 `erp.sales.replies`다. Procurement와 Sales는 자기 답장 토픽만 읽는다.
- eventType 이름(`OutboundRequested` 등)은 예시다. 실제 값은 Sales와 Inventory가 정한다.
- 결과 이벤트가 늦거나 오지 않는 것은 실패가 아니다. 재고가 이미 반영됐을 수 있으므로 타임아웃만으로 되돌리지 않고 실제 반영 여부를 확인한다.

### 소비

리스너는 `eventType`(필요하면 `aggregateType`)을 먼저 확인하고, 처리할 메시지만 payload를 변환한다. payload는 `JsonNode`로 받는다.

```java
@KafkaListener(topics = "erp.item.events", groupId = "erp-inventory.item-snapshot")
void onItemEvent(EventEnvelope<JsonNode> envelope) {
    if (!"ItemUpdated".equals(envelope.eventType())) {
        return;   // 처리하지 않는 메시지
    }
    ItemUpdatedPayload payload = jsonMapper.treeToValue(envelope.payload(), ItemUpdatedPayload.class);
    itemSnapshotService.apply(payload, envelope.aggregateVersion());
}
```

- Jackson 3의 `tools.jackson.databind.JsonNode`와 `tools.jackson.databind.json.JsonMapper`를 쓴다.
- 한 토픽에 형식이 다른 메시지가 섞일 수 있다. `EventEnvelope<ItemUpdatedPayload>`로 받으면 `eventType`을 확인하기 전에 변환하므로, 무시할 메시지도 변환 오류로 DLT에 들어갈 수 있다.
- 토픽의 모든 메시지가 같은 형식임이 확실하면 `EventEnvelope<payload 타입>`으로 바로 받아도 된다.
- `groupId`는 `{서비스}.{용도}`로 짓는다. 같은 토픽을 다른 용도로 읽으면 그룹을 나눈다.
- 리스너가 예외를 던지면 재시도 후 DLT로 간다. 다시 시도해도 성공할 수 없는 업무 거절(예: 없는 대상)은 예외로 던지지 말고 그 서비스의 규칙대로 기록하고 끝낸다.

### 이름 규칙

| 대상 | 규칙 | 예시 |
| --- | --- | --- |
| 이벤트 토픽 | `erp.{서비스}.events` | `erp.item.events` |
| 명령 토픽 | `erp.{서비스}.commands` (명령을 받는 서비스 기준) | `erp.inventory.commands` |
| 답장 토픽 | `erp.{서비스}.replies` (명령을 보낸 서비스 기준) | `erp.procurement.replies`, `erp.sales.replies` |
| DLT | `{원래 토픽}-dlt` (자동) | `erp.item.events-dlt` |
| `eventType` | 파스칼 케이스, 두 단어 이상 `{대상}{동작}`, 100자 이하 | `ItemUpdated`, `PurchaseOrderReceived` |
| `aggregateType` | 파스칼 케이스, 한 단어 이상, 100자 이하 | `Item`, `PurchaseOrder` |

- `eventType`과 `aggregateType`의 형식(파스칼 케이스, 길이)은 `EventEnvelope`가 검사한다.
- EVENT는 일어난 일을 과거형으로 짓는다: `ItemUpdated`, `InboundCompleted`, `InboundFailed`. 명령의 결과도 별도 유형 없이 EVENT로 보낸다.
- COMMAND는 요청한 동작에 `Requested`를 붙인다: `InboundRequested`.
- 어미만으로는 EVENT와 COMMAND를 구분할 수 없으므로 코드는 어미를 검사하지 않는다. 구분은 `messageType`으로 한다.
- 실제 `eventType` 값과 payload 타입은 보내는 서비스가 정하고 그 서비스 코드에 둔다.

### 멱등 처리

Kafka는 같은 메시지를 두 번 이상 전달할 수 있다. 발행 쪽 재시도, 커밋 전 재시작, 리밸런싱 때 다시 읽는 경우다. 소비자는 항상 같은 메시지가 다시 온다고 가정하고 만든다.

| 메시지 성격 | 처리 방법 |
| --- | --- |
| 최신 상태 전체를 담은 이벤트 (부품 스냅샷 등) | `aggregateVersion`을 비교해 저장된 값보다 오래된 이벤트는 버린다. 같은 버전은 덮어써도 결과가 같다 |
| 상태 전이 (PO 입고 완료 등) | `eventId`를 Inbox 테이블에 먼저 넣고, 이미 있으면 건너뛴다. 현재 상태에서 갈 수 없는 전이는 무시한다 |
| 수량 증감 (재고 입고, 출고 등) | Inbox에 더해 업무 키(예: PO 번호)의 유일 제약으로 같은 작업이 새 `eventId`로 다시 와도 한 번만 반영한다 |

- Inbox 저장과 업무 변경은 한 DB 트랜잭션에서 한다. 조회 후 저장이 아니라 `INSERT ... ON CONFLICT DO NOTHING`의 결과로 처음 받은 메시지인지 판단한다.
- 버전을 비교해 버리는 방식은 증감 이벤트에 쓰면 안 된다. 순서가 바뀐 증감은 버리면 수량이 틀어진다.
- 리스너는 DB 커밋이 끝난 뒤 반환해야 한다. 오프셋은 리스너가 정상 반환한 뒤 커밋된다(`ack-mode=record`).

## erp-common-outbox

업무 변경과 발행할 메시지를 한 DB 트랜잭션에 저장하고, 커밋된 메시지를 나중에 Kafka로 발행한다. Kafka가 멈춰 있어도 업무는 처리되고 메시지는 남는다.

```kotlin
implementation("com.preber:erp-common-outbox:$erpCommonVersion")
```

**도입할 때 할 일**

1. 모듈의 `erp-schema/outbox.sql`을 서비스의 다음 Flyway 버전(`V{번호}__create_outbox_events.sql`)으로 복사한다. 테이블이 없거나 컬럼이 다르면 `ddl-auto: validate`에서 기동이 실패한다.
2. 엔티티와 리포지토리는 자동으로 등록된다. 서비스에 `@EntityScan`이나 `@EnableJpaRepositories`를 직접 쓰면 이 등록이 무시되므로 `com.preber.erpcommon`을 함께 적는다.
3. Kafka가 없는 테스트에서는 `erp.outbox.relay.enabled=false`로 발행을 끈다. `erp.kafka.enabled=false`만 쓰면 기동에 실패한다.
4. 종료할 때 하던 배치를 끝내도록 최대 45초를 기다린다. 컨테이너의 종료 대기 시간을 그보다 길게 둔다.

```java
@Transactional
public void updateItem(Long itemId, ItemUpdateRequest request) {
    Item item = itemRepository.findById(itemId).orElseThrow();
    item.update(request);
    itemRepository.saveAndFlush(item);   // flush해야 증가한 version을 읽을 수 있다
    outbox.write("erp.item.events", EventEnvelope.event(
            "ItemUpdated", 1, "Item", item.getId(), item.getVersion(),
            ItemUpdatedPayload.from(item), clock.instant()));
}
```

- `OutboxEventWriter.write`는 트랜잭션 밖에서 호출하면 `IllegalStateException`이 난다.
- JPA `@Version`을 `aggregateVersion`으로 쓰면 `saveAndFlush` 뒤에 읽는다. flush 전에는 증가하기 전 값이다.

| 설정 (`erp.outbox.*`) | 기본값 | 설명 |
| --- | --- | --- |
| `relay.enabled` | `true` | 이 인스턴스에서 발행할지 여부. 꺼도 저장은 된다 |
| `poll-interval` | `1s` | 대기 메시지 조회 주기 |
| `batch-size` | `100` | 한 번에 선점하는 건수 |
| `max-attempts` | `10` | 최대 발행 시도 횟수 |
| `initial-backoff`, `max-backoff` | `5s`, `5m` | 재시도 간격. 실패할 때마다 두 배로 늘고 20% 안에서 흔든다 |
| `send-timeout` | `30s` | 한 배치를 모두 보낸 뒤 브로커 응답을 기다리는 시간. 프로듀서의 `delivery.timeout.ms`(기본값 25초)보다 길어야 한다 |
| `lease` | `60s` | 선점 유지 시간. `send-timeout`보다 15초 넘게 길어야 한다 |
| `retention` | `7d` | 발행 완료 메시지 보관 기간 |

**알아야 할 동작**

- 같은 메시지가 두 번 발행될 수 있다. 브로커 응답 뒤 기록 전에 멈추면 같은 `eventId`로 다시 보낸다. 소비자는 Inbox나 버전 비교로 걸러야 한다.
- 발행 순서를 보장하지 않는다. 한 건이 재시도로 밀리면 같은 대상의 뒤 메시지가 먼저 나갈 수 있다. 전체 상태를 담은 이벤트는 `aggregateVersion`으로 막고, 순서가 중요한 증감 이벤트에는 이 모듈만으로 부족하다.
- 10번 모두 실패하면(약 20분) `FAILED`로 남고 자동으로 다시 나가지 않는다. 원인을 해결한 뒤 `OutboxOperations.requeueFailed(eventId)`나 `requeueAllFailed(topic)`으로 다시 발행한다.

| 메트릭 | 의미 |
| --- | --- |
| `erp.outbox.pending` | 발행 대기 건수 |
| `erp.outbox.oldest.pending.age` | 가장 오래된 대기 메시지의 경과 시간(초) |
| `erp.outbox.failed` | 발행을 포기한 건수. 0보다 크면 알림을 보내고 확인한다 |
| `erp.outbox.publish` (`result=published, retry, failed`) | 발행 결과 횟수 |
| `erp.outbox.lease.expired` | 선점이 만료되어 복구한 횟수 |

메트릭은 서비스에 Micrometer `MeterRegistry`가 있을 때만 등록되고, 건수는 15초마다 갱신된다. 같은 DB를 보는 인스턴스마다 같은 건수를 보고하므로 합계가 아니라 최댓값으로 본다.

## erp-common-inbox

같은 메시지가 다시 전달돼도 업무를 한 번만 실행한다. 처리 기록과 업무 변경을 한 트랜잭션에 저장한다.

```kotlin
implementation("com.preber:erp-common-inbox:$erpCommonVersion")
```

모듈의 `erp-schema/inbox.sql`을 서비스의 Flyway 파일로 복사한다.

```java
@KafkaListener(topics = "erp.inventory.commands", groupId = "erp-inventory.inbound")
void onCommand(EventEnvelope<JsonNode> command) {
    if (!"PurchaseOrder".equals(command.aggregateType()) || !"InboundRequested".equals(command.eventType())) {
        return;   // SO 명령도 같은 토픽으로 들어온다
    }
    InboundRequestedPayload payload = jsonMapper.treeToValue(command.payload(), InboundRequestedPayload.class);
    inbox.process("erp-inventory.inbound", command,
            () -> {
                stockService.receive(payload);
                outbox.write("erp.procurement.replies", EventEnvelope.replyTo(
                        command, "InboundCompleted", 1, InboundCompletedPayload.of(command), clock.instant()));
            },
            StockException.class,   // 다시 시도해도 결과가 같은 업무 거절
            rejection -> outbox.write("erp.procurement.replies", EventEnvelope.replyTo(
                    command, "InboundFailed", 1, InboundFailedPayload.of(rejection), clock.instant())));
}
```

- 이미 처리한 메시지면 업무를 실행하지 않고 `false`를 돌려준다. 첫 번째 인자(소비자 이름)는 `groupId`와 같게 짓는다.
- 업무 거절이면 업무 변경을 모두 롤백하고, 새 트랜잭션에서 거절 결과를 남긴다. 업무 예외를 리스너에서 직접 잡으면 트랜잭션이 rollback-only가 되어 거절 결과도 저장되지 않으므로 이 메서드를 쓴다.
- 거절로 정하지 않은 예외는 그대로 던져 Kafka 재시도와 DLT로 간다. 일시 장애까지 거절로 처리하지 않도록 예외 타입을 좁게 정한다.
- Inbox는 같은 `eventId`만 막는다. 같은 업무가 새 `eventId`로 다시 오는 경우는 업무 키(예: 재고 이력의 PO 번호)의 유니크 제약으로 막는다.
- 기본 재시도는 약 25초라 그보다 긴 장애에서는 DLT로 간다. DLT로 간 메시지를 다시 보내 주는 곳이 없는 서비스는 `erp.kafka.retry.max-retries`를 늘린다. 늘릴수록 같은 파티션의 뒤 메시지가 오래 기다린다.

| 설정 (`erp.inbox.*`) | 기본값 | 설명 |
| --- | --- | --- |
| `retention` | `30d` | 처리 기록 보관 기간. Kafka 보관 기간과 DLT 재처리 기간보다 짧게 줄이지 않는다 |
| `cleanup.enabled` | `true` | 보관 기간이 지난 기록을 지울지 여부 |

## erp-common-saga

여러 서비스에 걸친 업무의 진행 상태를 저장한다. 업무를 가진 서비스(PO 입고는 Procurement, SO 출고는 Sales)만 쓴다. 단계와 보상 판단은 서비스가 한다.

```kotlin
implementation("com.preber:erp-common-saga:$erpCommonVersion")
```

모듈의 `erp-schema/saga.sql`을 서비스의 Flyway 파일로 복사한다.

```java
@Transactional
public void startReceiving(PurchaseOrder order) {
    order.startReceiving();
    SagaInstance saga = sagas.start(new SagaStart("PurchaseOrderReceiving", "PurchaseOrder", order.getId(),
            "WAITING_INVENTORY_INBOUND", null, Duration.ofMinutes(5)));
    outbox.write("erp.inventory.commands", EventEnvelope.command("InboundRequested", 1, "PurchaseOrder",
            order.getId(), InboundRequestedPayload.from(order), clock.instant(), saga.getSagaId(), null));
}

@KafkaListener(topics = "erp.procurement.replies", groupId = "erp-procurement.receiving")
void onResult(EventEnvelope<InboundResultPayload> result) {
    inbox.process("erp-procurement.receiving", result, () -> sagas.find(result.correlationId())
            .filter(SagaInstance::isActive)   // 끝난 Saga의 늦은 결과는 무시한다
            .ifPresent(saga -> finish(saga, result)));
}
```

- 상태는 `RUNNING → COMPLETED, FAILED, COMPENSATING`, `COMPENSATING → COMPENSATED, FAILED`로만 바뀐다. 끝난 Saga를 바꾸면 `IllegalStateException`이 난다.
- 같은 대상에 진행 중인 Saga가 있으면 `start`가 `SagaException`(`SAGA_ALREADY_ACTIVE`)을 던지고 API는 409로 응답한다. 끝난 뒤에는 새 Saga ID로 다시 시작할 수 있다.
- 다른 트랜잭션이 먼저 바꾼 Saga를 바꾸려 하면 `ObjectOptimisticLockingFailureException`이 난다. 리스너에서는 재시도로 해결된다.

**기한이 지난 Saga**

`SagaDeadlineHandler`를 빈으로 등록하면 기한이 지난 Saga를 넘겨받는다. 기한 초과는 실패가 아니라 결과를 아직 모른다는 뜻이다. 재고가 이미 반영됐을 수 있으므로 참여 서비스에 실제 반영 여부를 확인하고, 확인된 결과로만 상태를 바꾼다. 모듈은 Saga 상태를 스스로 바꾸지 않는다.

| 설정 (`erp.saga.deadline.*`) | 기본값 | 설명 |
| --- | --- | --- |
| `enabled` | `true` | 기한이 지난 Saga를 확인할지 여부 |
| `poll-interval` | `30s` | 기한이 지난 Saga를 찾는 주기 |
| `recheck-interval` | `1m` | 끝나지 않은 Saga를 다시 확인할 때까지의 시간 |
| `batch-size` | `50` | 한 주기에 확인하는 최대 건수. 한 건씩 선점한다 |

핸들러는 `recheck-interval` 안에 끝나야 한다. 더 오래 걸리면 다른 인스턴스가 같은 Saga를 확인할 수 있다.
