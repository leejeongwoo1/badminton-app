import 'package:material_ui/material_ui.dart';

import '../screens/login_screen.dart';
import 'auth_controller.dart';

/// 로그인이 필요한 동작(체크인·체육관 등록) 앞에서 부른다.
/// 이미 로그인했으면 바로 true, 아니면 로그인 화면(→ 회원가입)을 띄우고 로그인하면 true, 그냥 닫으면 false.
///
/// 로그인하는 순간 맨 아래 화면은 둘러보기 → 홈으로 바뀌므로, 부르는 쪽은 미리 잡아 둔 [navigator]로
/// 이어서 할 일을 한다 (둘러보기 화면의 context는 그때 이미 없어졌을 수 있다).
Future<bool> ensureLoggedIn(NavigatorState navigator, AuthController auth) async {
  if (auth.status == AuthStatus.loggedIn) return true;
  final loggedIn = await navigator.push<bool>(MaterialPageRoute(builder: (_) => LoginScreen(auth: auth)));
  return loggedIn == true && auth.status == AuthStatus.loggedIn;
}
