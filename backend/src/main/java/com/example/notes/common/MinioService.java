package com.example.notes.common;

import io.minio.BucketExistsArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.http.Method;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** MinIO 封装：预签名直传/下载 + 服务端直传。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MinioService implements ApplicationRunner {

    private final MinioClient client;
    private final AppProperties props;

    @Override
    public void run(ApplicationArguments args) {
        for (String bucket : new String[]{
                props.getMinio().getBucketAvatars(),
                props.getMinio().getBucketAssets(),
                props.getMinio().getBucketMaterials()}) {
            for (int attempt = 1; attempt <= 5; attempt++) {
                try {
                    boolean exists = client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
                    if (!exists) {
                        client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                        log.info("已创建 MinIO 桶: {}", bucket);
                    }
                    break;
                } catch (Exception e) {
                    if (attempt == 5) {
                        log.warn("MinIO 桶初始化失败（{}），对象存储功能不可用: {}", bucket, e.getMessage());
                    } else {
                        try {
                            Thread.sleep(2000L * attempt);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    }
                }
            }
        }
    }

    public String presignPut(String bucket, String objectKey) {
        return presign(bucket, objectKey, Method.PUT);
    }

    public String presignGet(String bucket, String objectKey) {
        return presign(bucket, objectKey, Method.GET);
    }

    private String presign(String bucket, String objectKey, Method method) {
        try {
            return client.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(method)
                    .bucket(bucket)
                    .object(objectKey)
                    .expiry(props.getMinio().getPresignSeconds(), TimeUnit.SECONDS)
                    .build());
        } catch (Exception e) {
            throw BizException.of(ErrorCode.INTERNAL, "生成对象存储地址失败: " + e.getMessage());
        }
    }

    public void put(String bucket, String objectKey, InputStream stream, long size, String contentType) {
        try {
            client.putObject(PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(objectKey)
                    .stream(stream, size, -1)
                    .contentType(contentType == null ? "application/octet-stream" : contentType)
                    .build());
        } catch (Exception e) {
            throw BizException.of(ErrorCode.INTERNAL, "文件上传失败: " + e.getMessage());
        }
    }

    public Map<String, String> uploadTicket(String bucket, String objectKey) {
        return Map.of("bucket", bucket, "objectKey", objectKey, "uploadUrl", presignPut(bucket, objectKey));
    }
}
