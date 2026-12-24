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
| Producer | `acks=all`, `enable.idempotence=true` | 브로커 재전송으로 같은 메시지가 두 번 기록되지 않게 한다 |
| Consumer | 자동 커밋 끔, `auto-offset-reset=earliest` | 리스너가 정상 처리한 뒤에만 오프셋을 커밋한다 |
| Listener | `ack-mode=record` | 레코드 하나를 처리할 때마다 커밋한다 |
| 재시도 | 1초 간격 3번 (`erp.kafka.retry.interval-ms`, `erp.kafka.retry.max-retries`) | 3번 재시도해도 실패하면 `{토픽}-dlt`로 원본 바이트를 보낸다 |

- JSON 변환에 실패한 메시지는 리스너를 실행하지 않고 DLT로 보낸다.
- 공통 설정을 끄려면 `erp.kafka.enabled=false`를 쓴다. Spring Boot 기본 Kafka 빈은 그대로 남는다.
- Kafka 트랜잭션(`spring.kafka.producer.transaction-id-prefix`)을 쓰면 공통 재시도와 DLT 처리를 넣지 않는다. 실패 처리는 그 서비스가 정한다.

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
  "correlationId": null,
  "causationId": null,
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
- `publish`는 브로커 응답을 기다리는 `CompletableFuture`를 돌려준다. 발행 성공을 기록해야 하면(Outbox) 결과를 확인한 뒤 기록한다.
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

### 후속 작업

- Outbox: 업무 변경과 발행할 메시지를 한 트랜잭션에 저장하고 Polling Publisher가 발행 (`erp-common-outbox`)
- Inbox: 받은 `eventId` 기록과 중복 건너뛰기 (`erp-common-inbox`)
- Saga: PO 입고, SO 출고처럼 여러 서비스에 걸친 흐름은 업무를 가진 서비스(Procurement, Sales) 안에서 조정 (PO 입고 먼저 구현 후 공통화 검토)
