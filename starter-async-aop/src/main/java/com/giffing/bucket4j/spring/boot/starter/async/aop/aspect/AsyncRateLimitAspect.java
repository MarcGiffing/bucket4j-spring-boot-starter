package com.giffing.bucket4j.spring.boot.starter.async.aop.aspect;

import com.giffing.bucket4j.spring.boot.starter.context.*;
import com.giffing.bucket4j.spring.boot.starter.context.metrics.MetricHandler;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Bucket4JBootProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.MethodProperties;
import com.giffing.bucket4j.spring.boot.starter.context.properties.Metrics;
import com.giffing.bucket4j.spring.boot.starter.context.properties.ProxyManagerProperties;
import com.giffing.bucket4j.spring.boot.starter.core.cache.AsyncCacheResolver;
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
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;

@Aspect
@RequiredArgsConstructor
@Slf4j
public class AsyncRateLimitAspect {

    private final RateLimitService rateLimitService;
    private final Bucket4JBootProperties bucket4JBootProperties;
    private final AsyncCacheResolver asyncCacheResolver;
    private final List<MetricHandler> metricHandlers;
    private final ImperativeTransactionState imperativeTransactionState;
    private final Map<String, RateLimitService.RateLimitConfigresult<Method, Object>> rateLimitConfigResults = new HashMap<>();
    private final Set<String> dryRunMethods = new HashSet<>();

    @PostConstruct
    public void init() {
        for (MethodProperties methodProperty : bucket4JBootProperties.getMethods()) {
            if (methodProperty.isDryRun()) {
                dryRunMethods.add(methodProperty.getName());
            }
            var proxyManagerWrapper = asyncCacheResolver.resolve(methodProperty.getCacheName(),
                    ProxyManagerProperties.merge(bucket4JBootProperties.getProxy(), methodProperty.getProxy()));
            var rateLimitConfig = RateLimitService.RateLimitConfig.<Method>builder()
                    .rateLimits(List.of(methodProperty.getRateLimit()))
                    .metricHandlers(metricHandlers)
                    .executePredicates(Map.of())
                    .cacheName(methodProperty.getCacheName())
                    .configVersion(0)
                    .keyFunction((rateLimit, params) -> {
                        KeyFilter<Method> keyFilter = rateLimitService.getKeyFilter(params.getRootObject().getName(), rateLimit);
                        return keyFilter.key(params);
                    })
                    .metrics(new Metrics(bucket4JBootProperties.getDefaultMethodMetricTags()))
                    .proxyWrapper(proxyManagerWrapper)
                    .onCacheError(Objects.requireNonNullElse(methodProperty.getOnCacheError(),
                            Objects.requireNonNullElse(bucket4JBootProperties.getOnCacheError(), CacheErrorStrategy.THROW)))
                    .build();
            rateLimitConfigResults.put(methodProperty.getName(), rateLimitService.configureRateLimit(rateLimitConfig));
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
        Class<?> returnType = method.getReturnType();

        if (!isAsyncReturnType(returnType)) {
            return joinPoint.proceed();
        }

        var ignoreRateLimitAnnotation = RateLimitAopUtils.getAnnotationFromMethodOrClass(method, IgnoreRateLimiting.class);
        if (ignoreRateLimitAnnotation != null) {
            return joinPoint.proceed();
        }
        if (!isSupportedAsyncReturnType(returnType)) {
            throw new IllegalStateException("Unsupported asynchronous return type for starter-async-aop: " + method);
        }

        var rateLimitAnnotation = RateLimitAopUtils.getAnnotationFromMethodOrClass(method, RateLimiting.class);
        if (imperativeTransactionState.isTransactionActive()) {
            throw transactionBoundaryException(method);
        }
        Method fallbackMethod = resolveFallbackMethod(joinPoint, method, rateLimitAnnotation);
        Map<String, Object> params = collectExpressionParameter(joinPoint.getArgs(), signature.getParameterNames());
        assertValidCacheName(rateLimitAnnotation);

        var annotationRateLimit = buildMainRateLimitConfiguration(rateLimitAnnotation);
        var rateLimitConfigResult = rateLimitConfigResults.get(rateLimitAnnotation.name());

        if (CompletionStage.class.isAssignableFrom(returnType)) {
            return processCompletionStage(joinPoint, method, fallbackMethod, params, annotationRateLimit, rateLimitConfigResult, rateLimitAnnotation);
        }
        if (Mono.class.isAssignableFrom(returnType)) {
            return processMono(joinPoint, method, fallbackMethod, params, annotationRateLimit, rateLimitConfigResult, rateLimitAnnotation);
        }
        if (Flux.class.isAssignableFrom(returnType)) {
            return processFlux(joinPoint, method, fallbackMethod, params, annotationRateLimit, rateLimitConfigResult, rateLimitAnnotation);
        }
        throw new IllegalStateException("Only CompletionStage, Mono and Flux return types are supported by starter-async-aop: " + method);
    }

    private Object processCompletionStage(ProceedingJoinPoint joinPoint,
                                          Method method,
                                          Method fallbackMethod,
                                          Map<String, Object> params,
                                          RateLimitOverride override,
                                          RateLimitService.RateLimitConfigresult<Method, Object> configResult,
                                          RateLimiting annotation) {
        return performRateLimit(configResult, method, params, override)
                .thenCompose(consumed -> {
                    if (shouldReject(consumed, annotation)) {
                        if (fallbackMethod != null) {
                            return invokeCompletionStage(fallbackMethod, joinPoint.getTarget(), joinPoint.getArgs());
                        }
                        return CompletableFuture.failedFuture(toRateLimitException(consumed, annotation));
                    }
                    var source = invokeCompletionStage(joinPoint, method);
                    if (!consumed.allConsumed()) {
                        return source;
                    }
                    return source
                            .thenCompose(result -> performPostRateLimit(configResult, method, params, result, override)
                                    .thenApply(ignored -> result));
                });
    }

    private static IllegalStateException transactionBoundaryException(Method method) {
        return new IllegalStateException("Asynchronous method-level @RateLimiting cannot defer method invocation beyond an "
                + "active imperative transaction because it may run on another thread: " + method);
    }

    private Mono<?> processMono(ProceedingJoinPoint joinPoint,
                                Method method,
                                Method fallbackMethod,
                                Map<String, Object> params,
                                RateLimitOverride override,
                                RateLimitService.RateLimitConfigresult<Method, Object> configResult,
                                RateLimiting annotation) {
        return Mono.defer(() -> {
            if (imperativeTransactionState.isTransactionActive()) {
                return Mono.error(transactionBoundaryException(method));
            }
            return Mono.fromFuture(performRateLimit(configResult, method, params, override))
                .flatMap(consumed -> {
                    if (shouldReject(consumed, annotation)) {
                        if (fallbackMethod != null) {
                            return invokeMono(fallbackMethod, joinPoint.getTarget(), joinPoint.getArgs());
                        }
                        return Mono.error(toRateLimitException(consumed, annotation));
                    }
                    var source = invokeMono(joinPoint, method);
                    if (!consumed.allConsumed() || configResult.getPostRateLimitChecks().isEmpty()) {
                        return source;
                    }
                    return source
                            .flatMap(result -> Mono.fromFuture(performPostRateLimit(configResult, method, params, result, override))
                                    .thenReturn(result))
                            .switchIfEmpty(Mono.defer(() -> Mono.fromFuture(
                                            performPostRateLimit(configResult, method, params, null, override))
                                    .then(Mono.empty())));
                });
        });
    }

    private Flux<?> processFlux(ProceedingJoinPoint joinPoint,
                                Method method,
                                Method fallbackMethod,
                                Map<String, Object> params,
                                RateLimitOverride override,
                                RateLimitService.RateLimitConfigresult<Method, Object> configResult,
                                RateLimiting annotation) {
        return Flux.defer(() -> {
            if (imperativeTransactionState.isTransactionActive()) {
                return Flux.error(transactionBoundaryException(method));
            }
            return Mono.fromFuture(performRateLimit(configResult, method, params, override))
                .flatMapMany(consumed -> {
                    if (shouldReject(consumed, annotation)) {
                        if (fallbackMethod != null) {
                            return invokeFlux(fallbackMethod, joinPoint.getTarget(), joinPoint.getArgs());
                        }
                        return Flux.error(toRateLimitException(consumed, annotation));
                    }
                    var source = invokeFlux(joinPoint, method);
                    if (!consumed.allConsumed() || configResult.getPostRateLimitChecks().isEmpty()) {
                        return source;
                    }
                    var postRateLimitApplied = new AtomicBoolean();
                    var rateLimitedSource = source.concatMap(result -> {
                        if (postRateLimitApplied.get()) {
                            return Mono.just(result);
                        }
                        return Mono.fromFuture(performPostRateLimit(configResult, method, params, result, override))
                                .doOnNext(applied -> {
                                    if (applied) {
                                        postRateLimitApplied.set(true);
                                    }
                                })
                                .thenReturn(result);
                    });
                    return rateLimitedSource.switchIfEmpty(Flux.defer(() -> Mono.fromFuture(
                                    performPostRateLimit(configResult, method, params, null, override))
                            .thenMany(Flux.empty())));
                });
        });
    }

    private boolean shouldReject(RateLimitConsumedResult consumed, RateLimiting annotation) {
        if (!consumed.allConsumed() && dryRunMethods.contains(annotation.name())) {
            log.info("dry-run; rate limit would reject method; configuration:{}", annotation.name());
            return false;
        }
        return !consumed.allConsumed();
    }

    private CompletableFuture<RateLimitConsumedResult> performRateLimit(
            RateLimitService.RateLimitConfigresult<Method, Object> configResult,
            Method method,
            Map<String, Object> params,
            RateLimitOverride override) {
        try {
            return performRateLimit(configResult, method, params, override, 0, null);
        } catch (Throwable error) {
            return CompletableFuture.failedFuture(error);
        }
    }

    private CompletableFuture<RateLimitConsumedResult> performRateLimit(
            RateLimitService.RateLimitConfigresult<Method, Object> configResult,
            Method method,
            Map<String, Object> params,
            RateLimitOverride override,
            int index,
            Long remainingLimit) {
        if (index >= configResult.getRateLimitChecks().size()) {
            return CompletableFuture.completedFuture(new RateLimitConsumedResult(true, remainingLimit, null));
        }

        var wrapper = configResult.getRateLimitChecks().get(index)
                .rateLimit(new ExpressionParams<>(method).addParams(params), override);
        if (wrapper == null) {
            return performRateLimit(configResult, method, params, override, index + 1, remainingLimit);
        }

        return asyncResult(wrapper).thenCompose(result -> {
            if (result.isSkipped()) {
                return performRateLimit(configResult, method, params, override, index + 1, remainingLimit);
            }
            Long newRemainingLimit = RateLimitService.getRemainingLimit(remainingLimit, result);
            if (!result.isConsumed()) {
                log.debug("rate-limit-consumed;limit:{};rate-limit-retry-after;limit:{}",
                        newRemainingLimit, result.getNanosToWaitForRefill());
                return CompletableFuture.completedFuture(new RateLimitConsumedResult(
                        false, newRemainingLimit, result.getNanosToWaitForRefill()));
            }
            return performRateLimit(configResult, method, params, override, index + 1, newRemainingLimit);
        });
    }

    private CompletableFuture<Boolean> performPostRateLimit(
            RateLimitService.RateLimitConfigresult<Method, Object> configResult,
            Method method,
            Map<String, Object> params,
            Object methodResult,
            RateLimitOverride override) {
        CompletableFuture<Boolean> result = CompletableFuture.completedFuture(false);
        for (var postRateLimitCheck : configResult.getPostRateLimitChecks()) {
            result = result.thenCompose(applied -> {
                var wrapper = postRateLimitCheck.rateLimit(new ExpressionParams<>(method).addParams(params), methodResult, override);
                if (wrapper == null) {
                    return CompletableFuture.completedFuture(applied);
                }
                return asyncResult(wrapper).thenApply(rateLimitResult -> {
                    log.debug("post-rate-limit;remaining-tokens:{}", rateLimitResult.getRemainingTokens());
                    return true;
                });
            });
        }
        return result;
    }

    private static CompletableFuture<RateLimitResult> asyncResult(RateLimitResultWrapper wrapper) {
        CompletableFuture<RateLimitResult> future = wrapper.isSynchronous()
                ? CompletableFuture.completedFuture(wrapper.getRateLimitResult())
                : wrapper.getRateLimitResultCompletableFuture();
        return future.thenApply(result -> Objects.requireNonNull(result,
                "Asynchronous rate-limit result completed with null"));
    }

    private static CompletableFuture<Object> invokeCompletionStage(ProceedingJoinPoint joinPoint, Method method) {
        try {
            Object result = joinPoint.proceed();
            if (!(result instanceof CompletionStage<?> completionStage)) {
                return CompletableFuture.failedFuture(new IllegalStateException(
                        "Expected CompletionStage result from " + method));
            }
            return completionStage.thenApply(value -> (Object) value).toCompletableFuture();
        } catch (Throwable error) {
            return CompletableFuture.failedFuture(error);
        }
    }

    private static CompletableFuture<Object> invokeCompletionStage(Method method, Object target, Object[] args) {
        try {
            Object result = invoke(method, target, args);
            if (!(result instanceof CompletionStage<?> completionStage)) {
                return CompletableFuture.failedFuture(new IllegalStateException(
                        "Expected CompletionStage result from fallback method " + method));
            }
            return completionStage.thenApply(value -> (Object) value).toCompletableFuture();
        } catch (Throwable error) {
            return CompletableFuture.failedFuture(error);
        }
    }

    private static Mono<?> invokeMono(ProceedingJoinPoint joinPoint, Method method) {
        return Mono.defer(() -> {
            try {
                Object result = joinPoint.proceed();
                if (result instanceof Mono<?> mono) {
                    return mono;
                }
                return Mono.error(new IllegalStateException("Expected Mono result from " + method));
            } catch (Throwable error) {
                return Mono.error(error);
            }
        });
    }

    private static Mono<?> invokeMono(Method method, Object target, Object[] args) {
        return Mono.defer(() -> {
            try {
                Object result = invoke(method, target, args);
                if (result instanceof Mono<?> mono) {
                    return mono;
                }
                return Mono.error(new IllegalStateException("Expected Mono result from fallback method " + method));
            } catch (Throwable error) {
                return Mono.error(error);
            }
        });
    }

    private static Flux<?> invokeFlux(ProceedingJoinPoint joinPoint, Method method) {
        return Flux.defer(() -> {
            try {
                Object result = joinPoint.proceed();
                if (result instanceof Flux<?> flux) {
                    return flux;
                }
                return Flux.error(new IllegalStateException("Expected Flux result from " + method));
            } catch (Throwable error) {
                return Flux.error(error);
            }
        });
    }

    private static Flux<?> invokeFlux(Method method, Object target, Object[] args) {
        return Flux.defer(() -> {
            try {
                Object result = invoke(method, target, args);
                if (result instanceof Flux<?> flux) {
                    return flux;
                }
                return Flux.error(new IllegalStateException("Expected Flux result from fallback method " + method));
            } catch (Throwable error) {
                return Flux.error(error);
            }
        });
    }

    private static Object invoke(Method method, Object target, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException error) {
            throw error.getCause();
        }
    }

    private static Method resolveFallbackMethod(ProceedingJoinPoint joinPoint, Method method, RateLimiting annotation) throws NoSuchMethodException {
        if (!StringUtils.hasText(annotation.fallbackMethodName())) {
            return null;
        }

        var fallbackMethods = Arrays.stream(method.getDeclaringClass().getMethods())
                .filter(candidate -> candidate.getName().equals(annotation.fallbackMethodName()))
                .toList();
        if (fallbackMethods.size() > 1) {
            throw new IllegalStateException("Found " + fallbackMethods.size() + " fallbackMethods for " + annotation.fallbackMethodName());
        }
        if (fallbackMethods.isEmpty()) {
            return null;
        }
        return joinPoint.getTarget().getClass().getMethod(annotation.fallbackMethodName(), ((MethodSignature) joinPoint.getSignature()).getParameterTypes());
    }

    private static boolean isAsyncReturnType(Class<?> returnType) {
        return CompletionStage.class.isAssignableFrom(returnType)
                || Mono.class.isAssignableFrom(returnType)
                || Flux.class.isAssignableFrom(returnType)
                || hasReactiveStreamsPublisherType(returnType, new HashSet<>());
    }

    private static boolean isSupportedAsyncReturnType(Class<?> returnType) {
        if (CompletionStage.class.isAssignableFrom(returnType)) {
            return returnType.isAssignableFrom(CompletableFuture.class);
        }
        return returnType == Mono.class || returnType == Flux.class;
    }

    private static boolean hasReactiveStreamsPublisherType(Class<?> type, Set<Class<?>> visited) {
        if (type == null || !visited.add(type)) {
            return false;
        }
        if (type.getName().equals("org.reactivestreams.Publisher")) {
            return true;
        }
        for (Class<?> interfaceType : type.getInterfaces()) {
            if (hasReactiveStreamsPublisherType(interfaceType, visited)) {
                return true;
            }
        }
        return hasReactiveStreamsPublisherType(type.getSuperclass(), visited);
    }

    private static Map<String, Object> collectExpressionParameter(Object[] args, String[] parameterNames) {
        Map<String, Object> params = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            log.debug("expression-params;name:{};arg:{}", parameterNames[i], args[i]);
            params.put(parameterNames[i], args[i]);
        }
        return params;
    }

    private static RateLimitOverride buildMainRateLimitConfiguration(RateLimiting annotation) {
        return RateLimitOverride.builder()
                .executeCondition(annotation.executeCondition())
                .cacheKey(annotation.cacheKey())
                .skipCondition(annotation.skipCondition())
                .build();
    }

    private void assertValidCacheName(RateLimiting annotation) {
        if (!rateLimitConfigResults.containsKey(annotation.name())) {
            throw new IllegalStateException("Could not find cache " + annotation.name());
        }
    }

    private static RateLimitException toRateLimitException(RateLimitConsumedResult result, RateLimiting annotation) {
        return new RateLimitException(
                result.retryAfterNanoSeconds(),
                result.remainingLimit(),
                annotation.name(),
                annotation.cacheKey());
    }

    private record RateLimitConsumedResult(boolean allConsumed, Long remainingLimit, Long retryAfterNanoSeconds) {
    }
}
