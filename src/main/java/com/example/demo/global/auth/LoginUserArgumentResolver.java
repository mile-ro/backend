package com.example.demo.global.auth;

import com.example.demo.session.controller.SessionCookies;
import com.example.demo.session.service.SessionService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * {@link LoginUser}가 붙은 Long 파라미터에 세션 쿠키의 사용자 번호를 넣는다.
 * Long이 아니면 건너뛰지 않고 막는다. 건너뛰면 스프링이 ?userId= 쿼리 값을 넣어 다른 사용자를 사칭할 수 있다.
 */
@Component
@RequiredArgsConstructor
public class LoginUserArgumentResolver implements HandlerMethodArgumentResolver {

    private final SessionService sessionService;
    private final SessionCookies sessionCookies;

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(LoginUser.class);
    }

    @Override
    public Long resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        if (!Long.class.equals(parameter.getParameterType())) {
            throw new IllegalStateException("@LoginUser는 Long에만 쓸 수 있습니다: " + parameter);
        }
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        return sessionService.authenticate(sessionCookies.read(request));
    }
}
