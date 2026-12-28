import 'package:badminton_app/gym/phone_number.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('숫자만 치면 칠 때마다 하이픈이 들어간다', () {
    expect(formatPhone('031'), '031');
    expect(formatPhone('0311'), '031-1');
    expect(formatPhone('0311234'), '031-123-4');
    expect(formatPhone('0311234567'), '031-123-4567');
    expect(formatPhone('03112345678'), '031-1234-5678');
    expect(formatPhone('01012345678'), '010-1234-5678');
    expect(formatPhone('021234567'), '02-123-4567');
    expect(formatPhone('0212345678'), '02-1234-5678');
    expect(formatPhone('15881234'), '1588-1234');
  });

  test('하이픈을 넣어 붙여 넣어도 같은 모양, 너무 길면 자른다', () {
    expect(formatPhone('031-1234-5678'), '031-1234-5678');
    expect(formatPhone('010 1234 5678'), '010-1234-5678');
    expect(formatPhone('010123456789'), '010-1234-5678');
    expect(formatPhone('158812345'), '1588-1234');
  });

  test('완성된 번호만 통과', () {
    for (final ok in ['02-123-4567', '02-1234-5678', '031-123-4567', '010-1234-5678', '1588-1234']) {
      expect(isValidPhone(ok), isTrue, reason: ok);
    }
    for (final bad in ['', '031-123-4', '1234-5', '03-123-4567', '0311234567']) {
      expect(isValidPhone(bad), isFalse, reason: bad);
    }
  });

  test('입력칸: 숫자 아닌 글자는 버리고 하이픈을 넣는다', () {
    final f = PhoneInputFormatter();
    final out = f.formatEditUpdate(TextEditingValue.empty, const TextEditingValue(text: '031a1234567'));
    expect(out.text, '031-123-4567');
    expect(out.selection.baseOffset, out.text.length);
  });
}
