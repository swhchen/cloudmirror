# k6 压测原始摘要

## 20 节点 / 19 边（默认 SCALE=20）
```
http_req_failed
http_req_duration..............: avg=514.06µs min=0s med=523.5µs  max=11.8ms  p(90)=1ms    p(95)=1.17ms
http_req_failed................: 0.00%  0 out of 631402
http_reqs......................: 631402 15784.952212/s
iterations.....................: 631402 15784.952212/s
running (0m40.0s), 00/20 VUs, 631402 complete and 0 interrupted iterations
```

## 200 节点 / 199 边（SCALE=200）
```
http_req_failed
http_req_duration..............: avg=10.81ms min=2.86ms med=10.06ms max=52.14ms p(90)=16.6ms  p(95)=18.89ms
http_req_failed................: 0.00%  0 out of 39397
http_reqs......................: 39397  984.800991/s
iterations.....................: 39397  984.800991/s
running (0m40.0s), 00/20 VUs, 39397 complete and 0 interrupted iterations
```

完整曲线见仓库父目录的 perf/results/*.txt（单文件 160MB，交付包内未带）。
