import 'package:flutter/services.dart';

/// 체육관 대표번호. 숫자만 입력받고 하이픈은 앱이 넣는다 (서버도 항상 하이픈이 들어간 모양으로 저장).
/// 02-123-4567, 02-1234-5678, 031-123-4567, 010-1234-5678, 1588-1234

/// 서버 PhoneNumber.PATTERN과 같은 숫자 묶음 (여기서는 하이픈이 이미 들어가 있다)
final _complete = RegExp(r'^(02-\d{3,4}-\d{4}|0[13-9]\d-\d{3,4}-\d{4}|1\d{3}-\d{4})$');

bool isValidPhone(String text) => _complete.hasMatch(text);

/// 입력 중인 숫자에 하이픈을 넣는다. 서울(02)만 지역번호 두 자리, 1588 같은 번호는 4-4.
String formatPhone(String input) {
  var d = input.replaceAll(RegExp(r'\D'), '');
  if (d.startsWith('1')) {
    if (d.length > 8) d = d.substring(0, 8);
    return d.length <= 4 ? d : '${d.substring(0, 4)}-${d.substring(4)}';
  }
  final area = d.startsWith('02') ? 2 : 3;
  final max = area + 8;
  if (d.length > max) d = d.substring(0, max);
  if (d.length <= area) return d;
  final rest = d.substring(area);
  if (rest.length <= 3) return '${d.substring(0, area)}-$rest';
  // 가운데는 3자리, 끝까지 다 치면(최대 길이) 4자리
  final middle = rest.length == 8 ? 4 : 3;
  if (rest.length <= middle) return '${d.substring(0, area)}-$rest';
  return '${d.substring(0, area)}-${rest.substring(0, middle)}-${rest.substring(middle)}';
}

/// 칠 때마다 숫자만 남기고 하이픈을 다시 넣는다 (커서는 끝으로)
class PhoneInputFormatter extends TextInputFormatter {
  @override
  TextEditingValue formatEditUpdate(TextEditingValue oldValue, TextEditingValue newValue) {
    var digits = newValue.text.replaceAll(RegExp(r'\D'), '');
    // 하이픈 바로 뒤에서 지우면 하이픈만 지워지고 다시 생기므로, 그 앞 숫자를 지운다
    final oldDigits = oldValue.text.replaceAll(RegExp(r'\D'), '');
    if (newValue.text.length < oldValue.text.length && digits == oldDigits && digits.isNotEmpty) {
      digits = digits.substring(0, digits.length - 1);
    }
    final text = formatPhone(digits);
    return TextEditingValue(
      text: text,
      selection: TextSelection.collapsed(offset: text.length),
    );
  }
}
