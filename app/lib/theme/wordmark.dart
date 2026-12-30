import 'package:material_ui/material_ui.dart';

import 'brand_colors.dart';

/// 번개민턴 워드마크 로고 (#46 D안). 밝은 배경엔 검은 글자(light), 어두운 배경엔 흰 글자(dark).
/// 원본(2400x800)은 위아래·양옆에 여백이 넓어서 글자는 [width]의 절반 정도 크기로 보인다.
class Wordmark extends StatelessWidget {
  const Wordmark({super.key, this.width = 320, this.onDark});

  final double width;

  /// 어두운 배경 위인지. null이면 지금 테마의 밝기로 정한다.
  final bool? onDark;

  static const lightAsset = 'assets/logo/wordmark_light.png';
  static const darkAsset = 'assets/logo/wordmark_dark.png';

  @override
  Widget build(BuildContext context) {
    final dark = onDark ?? Theme.of(context).brightness == Brightness.dark;
    return Image.asset(
      dark ? darkAsset : lightAsset,
      width: width,
      semanticLabel: '번개민턴',
      filterQuality: FilterQuality.medium,
    );
  }
}

/// 앱을 켜서 로그인 상태를 읽는 동안 보이는 화면 (어두운 배경 + 흰 워드마크).
/// 안드로이드 기본 시작 화면(launch_background)도 같은 색이라 자연스럽게 이어진다.
class SplashScreen extends StatelessWidget {
  const SplashScreen({super.key});

  static const background = BrandColors.dark;

  @override
  Widget build(BuildContext context) {
    return const Scaffold(
      backgroundColor: background,
      body: Center(child: Wordmark(width: 360, onDark: true)),
    );
  }
}

/// 앱 아이콘과 같은 작은 로고 (노랑 둥근 사각형 + 검은 번개). 첫 화면 상단의 '번개민턴' 앞에 쓴다.
class BrandMark extends StatelessWidget {
  const BrandMark({super.key, this.size = 26});

  final double size;

  @override
  Widget build(BuildContext context) {
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(color: BrandColors.primary, borderRadius: BorderRadius.circular(size * 0.24)),
      child: Icon(Icons.bolt, size: size * 0.8, color: BrandColors.dark),
    );
  }
}
