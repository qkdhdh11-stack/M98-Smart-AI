# M98 Smart AI

M98 AI 스마트 안경 + Galaxy Watch7를 위한 개인용 Android 앱 프로젝트.

> **상태:** v0.1 개발 초기. 최초 APK는 안경 BLE 연결과 제어 명령을 확인하는 테스트 앱이며, Gemini / 오프라인 번역 / 워치 기능은 아직 구현되지 않았습니다.

## 첫 빌드 목표
- EYEVUE를 종료한 상태에서 페어링된 M98 안경으로 BLE 연결
- AA12/AA13/AA14/AA15 서비스·특성 탐색, 알림 구독
- 마이크 시작(57 00), 종료(56 00), 사진 촬영(22 31) 명령 송신
- 배터리 패킷(53 00 XX), 호출 신호(97 01), 상태 패킷 로깅
- GitHub Actions로 디버그 APK 빌드

## 원칙
- 추가 유료 API 사용 없음, 광고 없음
- 개인 민감정보/API 키/원본 제조사 APK는 이 저장소에 올리지 않음
- 확인되지 않은 기능은 구현·검증 전까지 동작한다고 주장하지 않음
- 단계별 현장 테스트. 안경 펌웨어·초기화 명령은 절대 발신하지 않음

문서: [요구사항](docs/REQUIREMENTS.md) · [확인된 프로토콜](docs/PROTOCOL.md)

APK: GitHub의 **Actions → Build Android APK → Artifacts**에서 다운로드.

빌드가 완성되기 전에는 EYEVUE 앱을 삭제하지 마세요.
