package io.github.leejeongwoo1.badminton.gym;

/**
 * 체육관 대표번호. 하이픈이 있든 없든 받아서 항상 하이픈이 들어간 모양으로 저장한다.
 * 02-123-4567, 02-1234-5678, 031-123-4567, 010-1234-5678, 1588-1234
 * (DB의 기존 값은 V9가 같은 규칙으로 맞춤)
 */
public final class PhoneNumber {

    /** 요청 검사용: 숫자 묶음이 맞으면 하이픈은 있어도 없어도 된다 */
    public static final String PATTERN = "^\\s*(02-?\\d{3,4}-?\\d{4}|0[13-9]\\d-?\\d{3,4}-?\\d{4}|1\\d{3}-?\\d{4})\\s*$";

    private PhoneNumber() {
    }

    /** PATTERN을 통과한 값을 하이픈이 들어간 모양으로 바꾼다 */
    public static String normalize(String phone) {
        String d = phone.replaceAll("\\D", "");
        if (d.startsWith("1")) {                       // 1588-1234
            return d.substring(0, 4) + "-" + d.substring(4);
        }
        int area = d.startsWith("02") ? 2 : 3;         // 서울만 지역번호 두 자리
        int middle = d.length() - area - 4;            // 가운데 3자리 또는 4자리
        return d.substring(0, area) + "-" + d.substring(area, area + middle) + "-" + d.substring(area + middle);
    }
}
