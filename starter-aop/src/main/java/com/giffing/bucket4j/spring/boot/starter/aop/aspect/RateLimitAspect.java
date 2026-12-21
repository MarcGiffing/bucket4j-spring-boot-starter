package com.giffing.bucket4j.spring.boot.starter.aop.aspect;

import com.giffing.bucket4j.spring.boot.starter.context.*;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricHandler;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Metrics;
import com.giffing.bucket4j.spring.boot.starter.context.properties.ProxyManagerProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.SyncCacheResolver;
import com.giffing.bucket4j.spring.boot.starter.core.service.RateLimitService;
import com.giffing.bucket4j.spring.boot.starter.core.utils.RateLimitAopUtils;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.CompletionStage;

/**
 * Creates an Aspect around methods annotated with @{@link RateLimiting}. It prevents the execution of the method
 * if rate limit should be executed.
 */
@Aspect
@RequiredArgsConstructor
@Slf4j
public class RateLimitAspect {

    private final RateLimitService rateLimitService;

    private final Bucket4JBootProperties bucket4JBootProperties;

    private final SyncCacheResolver syncCacheResolver;

    private final List<MetricHandler> metricHandlers;

    private final ApplicationContext applicationContext;

    private final Map<String, RateLimitService.RateLimitConfigresult<Method, Object>> rateLimitConfigResults = new HashMap<>();
    private final Set<String> dryRunMethods = new HashSet<>();

    @PostConstruct
    public void init() {
        for (var methodProperty : bucket4JBootProperties.getMethods()) {
            if (methodProperty.isDryRun()) {
                dryRunMethods.add(methodProperty.getName());
            }
            var proxyManagerWrapper = syncCacheResolver.resolve(methodProperty.getCacheName(),
                    ProxyManagerProperties.merge(bucket4JBootProperties.getProxy(), methodProperty.getProxy()));
            var rateLimitConfig = RateLimitService.RateLimitConfig.<Method>builder()
                    .rateLimits(List.of(methodProperty.getRateLimit()))
                    .metricHandlers(metricHandlers)
                    .executePredicates(Map.of())
                    .cacheName(methodProperty.getCacheName())
                    .configVersion(0)
                    .keyFunction((rl, sr) -> {
                        KeyFilter<Method> keyFilter = rateLimitService.getKeyFilter(sr.getRootObject().getName(), rl);
                        return keyFilter.key(sr);
                    })
                    .metrics(new Metrics(bucket4JBootProperties.getDefaultMethodMetricTags()))
                    .proxyWrapper(proxyManagerWrapper)
                    .onCacheError(Objects.requireNonNullElse(methodProperty.getOnCacheError(),
                            Objects.requireNonNullElse(bucket4JBootProperties.getOnCacheError(), CacheErrorStrategy.THROW)))
                    .build();
            var rateLimitConfigResult = rateLimitService.configureRateLimit(rateLimitConfig);
            rateLimitConfigResults.put(methodProperty.getName(), rateLimitConfigResult);
        }
    }

    @Pointcut("execution(public * *(..))")
    public void publicMethod() {
    }

    @Pointcut("@annotation(com.giffing.bucket4j.spring.boot.starter.context.RateLimiting)")
    private void methodsAnnotatedWithRateLimitAnnotation() {
    }

    @Pointcut("@within(com.giffing.bucket4j.spring.boot.starter.context.RateLimiting) && publicMethod()")
    private void classAnnotatedWithRateLimitAnnotation() {

    }

    @Around("methodsAnnotatedWithRateLimitAnnotation() || classAnnotatedWithRateLimitAnnotation()")
    public Object processMethodsAnnotatedWithRateLimitAnnotation(ProceedingJoinPoint joinPoint) throws Throwable {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = AopUtils.getMostSpecificMethod(signature.getMethod(),
                AopProxyUtils.ultimateTargetClass(joinPoint.getTarget()));

        var ignoreRateLimitAnnotation = RateLimitAopUtils.getAnnotationFromMethodOrClass(method, IgnoreRateLimiting.class);
        if (isAsyncReturnType(method.getReturnType(), new HashSet<>())) {
            if (ignoreRateLimitAnnotation != null) {
                return joinPoint.proceed();
            }
            if (RateLimitAopUtils.getAnnotationFromMethodOrClass(method, RateLimiting.class) != null
                    && !applicationContext.containsBean("asyncRateLimitAspect")) {
                throw new IllegalStateException("Asynchronous method-level @RateLimiting requires starter-async-aop "
                        + "and an AsyncCacheResolver: " + method);
            }
            return joinPoint.proceed();
        }

        // if the class or method is annotated with IgnoreRateLimiting we will skip rate limiting
        if (ignoreRateLimitAnnotation != null) {
            return joinPoint.proceed();
        }

        var rateLimitAnnotation = RateLimitAopUtils.getAnnotationFromMethodOrClass(method, RateLimiting.class);

        Method fallbackMethod = null;
        if (StringUtils.hasText(rateLimitAnnotation.fallbackMethodName())) {

            var fallbackMethods = Arrays.stream(method.getDeclaringClass().getMethods())
                    .filter(p -> p.getName().equals(rateLimitAnnotation.fallbackMethodName()))
                    .toList();
            if (fallbackMethods.size() > 1) {
                throw new IllegalStateException("Found " + fallbackMethods.size() + " fallbackMethods for " + rateLimitAnnotation.fallbackMethodName());
            }
            if (!fallbackMethods.isEmpty()) {
                fallbackMethod = joinPoint.getTarget().getClass().getMethod(rateLimitAnnotation.fallbackMethodName(), ((MethodSignature) joinPoint.getSignature()).getParameterTypes());
            }
        }

        Map<String, Object> params = collectExpressionParameter(
                joinPoint.getArgs(),
                signature.getParameterNames());

        assertValidCacheName(rateLimitAnnotation);

        var annotationRateLimit = buildMainRateLimitConfiguration(rateLimitAnnotation);
        var rateLimitConfigResult = rateLimitConfigResults.get(rateLimitAnnotation.name());

        RateLimitConsumedResult consumedResult = performRateLimit(rateLimitConfigResult, method, params, annotationRateLimit);

        Object methodResult;

        if (consumedResult.allConsumed() || dryRunMethods.contains(rateLimitAnnotation.name())) {
            if (!consumedResult.allConsumed()) {
                log.info("dry-run; rate limit would reject method; configuration:{}", rateLimitAnnotation.name());
            }
            // no rate limit - execute the surrounding method
            methodResult = joinPoint.proceed();
            if (consumedResult.allConsumed()) {
                performPostRateLimit(rateLimitConfigResult, method, params, methodResult, annotationRateLimit);
            }
        } else if (fallbackMethod != null) {
            return fallbackMethod.invoke(joinPoint.getTarget(), joinPoint.getArgs());
        } else {
            throw new RateLimitException(
                    consumedResult.retryAfterNanoSeconds,
                    consumedResult.remainingLimit,
                    rateLimitAnnotation.name(),
                    rateLimitAnnotation.cacheKey()
            );
        }

        return methodResult;
    }


    private static void performPostRateLimit(RateLimitService.RateLimitConfigresult<Method, Object> rateLimitConfigResult,
                                             Method method, Map<String, Object> params, Object methodResult,
                                             RateLimitOverride override) {
        for (var rlc : rateLimitConfigResult.getPostRateLimitChecks()) {
            var result = rlc.rateLimit(new ExpressionParams<>(method).addParams(params), methodResult, override);
            if (result != null) {
                log.debug("post-rate-limit;remaining-tokens:{}", result.getRateLimitResult().getRemainingTokens());
            }
        }
    }

    private static RateLimitConsumedResult performRateLimit(RateLimitService.RateLimitConfigresult<Method, Object> rateLimitConfigResult, Method method, Map<String, Object> params, RateLimitOverride annotationRateLimit) {
        boolean allConsumed = true;
        Long remainingLimit = null;
        Long retryAfterNanoSeconds = null;
        for (RateLimitCheck<Method> rl : rateLimitConfigResult.getRateLimitChecks()) {
            var wrapper = rl.rateLimit(new ExpressionParams<>(method).addParams(params), annotationRateLimit);
            if (wrapper != null) {
                var rateLimitResult = wrapper.getRateLimitResult();
                remainingLimit = RateLimitService.getRemainingLimit(remainingLimit, rateLimitResult);
                retryAfterNanoSeconds = rateLimitResult.getNanosToWaitForRefill();
                if (!rateLimitResult.isConsumed()) {
                    allConsumed = false;
                    break;
                }
            }
        }
        if (allConsumed) {
            log.debug("rate-limit-remaining;limit:{}", remainingLimit);
        } else {
            log.debug("rate-limit-consumed;limit:{};rate-limit-retry-after;limit:{}", remainingLimit, retryAfterNanoSeconds);
        }
        return new RateLimitConsumedResult(allConsumed, remainingLimit, retryAfterNanoSeconds);
    }

    private record RateLimitConsumedResult(boolean allConsumed, Long remainingLimit, Long retryAfterNanoSeconds) {
    }

    private static RateLimitOverride buildMainRateLimitConfiguration(RateLimiting rateLimitAnnotation) {
        return RateLimitOverride.builder()
                .executeCondition(rateLimitAnnotation.executeCondition())
                .cacheKey(rateLimitAnnotation.cacheKey())
                .skipCondition(rateLimitAnnotation.skipCondition())
                .build();
    }

    private void assertValidCacheName(RateLimiting rateLimitAnnotation) {
        if (!rateLimitConfigResults.containsKey(rateLimitAnnotation.name())) {
            throw new IllegalStateException("Could not find cache " + rateLimitAnnotation.name());
        }
    }

    private static Map<String, Object> collectExpressionParameter(Object[] args, String[] parameterNames) {
        Map<String, Object> params = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            log.debug("expresion-params;name:{};arg:{}", parameterNames[i], args[i]);
            params.put(parameterNames[i], args[i]);
        }
        return params;
    }

    private static boolean isAsyncReturnType(Class<?> returnType, Set<Class<?>> visited) {
        if (returnType == null || !visited.add(returnType)) {
            return false;
        }
        if (CompletionStage.class.isAssignableFrom(returnType)) {
            return true;
        }
        if (returnType.getName().equals("org.reactivestreams.Publisher")) {
            return true;
        }
        for (Class<?> interfaceType : returnType.getInterfaces()) {
            if (isAsyncReturnType(interfaceType, visited)) {
                return true;
            }
        }
        return isAsyncReturnType(returnType.getSuperclass(), visited);
    }


}
