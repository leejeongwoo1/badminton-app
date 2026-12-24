/// 서버 주소. 실행할 때 바꿀 수 있다: flutter run --dart-define=API_BASE_URL=https://...
/// 기본값 10.0.2.2는 안드로이드 에뮬레이터에서 본 내 컴퓨터(localhost)다.
const apiBaseUrl = String.fromEnvironment(
  'API_BASE_URL',
  defaultValue: 'http://10.0.2.2:8080/api/v1',
);
