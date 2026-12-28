package io.github.leejeongwoo1.badminton.global.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 컨트롤러 파라미터에 붙이면 access 토큰의 사용자 번호(sub)가 들어온다.
 * 예: {@code public ... getCurrent(@CurrentUserId Long userId)}
 * 토큰 없이도 여는 경로에서는 {@code @CurrentUserId(required = false)} → 토큰이 없으면 null.
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentUserId {

    /** false면 토큰이 없을 때 401 대신 null */
    boolean required() default true;
}
