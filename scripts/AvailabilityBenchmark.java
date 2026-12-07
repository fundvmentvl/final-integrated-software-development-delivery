import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
public class AvailabilityBenchmark {
    public static void main(String[] args) throws Exception {
        String base=args[0], phase=args[1]; Path output=Path.of(args[2]);Files.createDirectories(output);
        int concurrency=4, requests=2000, rounds=5, warmup=500;
        try(var client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            var request=HttpRequest.newBuilder(URI.create(base+"/api/availability")).timeout(Duration.ofSeconds(10)).GET().build();
            for(int i=0;i<warmup;i++)check(client.send(request,HttpResponse.BodyHandlers.ofString()));
            var summary=new StringBuilder("phase,round,requests,concurrency,errors,throughput_rps,median_ms,p95_ms\n");
            var raw=new StringBuilder("phase,round,request,latency_ms\n");
            System.out.println("Workload: GET /api/availability; 1000 slots, 990 booked, 10 available; 500 warmups; 5 rounds x 2000 requests; concurrency 4.");
            for(int round=1;round<=rounds;round++) {
                long[] latencies=new long[requests];var errors=new java.util.concurrent.atomic.AtomicInteger();
                var ready=new CountDownLatch(concurrency);var start=new CountDownLatch(1);
                try(var pool=Executors.newFixedThreadPool(concurrency)) {
                    List<Future<?>> jobs=new ArrayList<>();
                    for(int worker=0;worker<concurrency;worker++) {
                        final int w=worker;
                        jobs.add(pool.submit(()->{
                            ready.countDown();try{start.await();}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new RuntimeException(ex);}
                            for(int i=w;i<requests;i+=concurrency) {
                                long t=System.nanoTime();
                                try{check(client.send(request,HttpResponse.BodyHandlers.ofString()));}catch(Exception ex){errors.incrementAndGet();}
                                latencies[i]=System.nanoTime()-t;
                            }
                        }));
                    }
                    if(!ready.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Workers did not start");
                    long began=System.nanoTime();start.countDown();for(var job:jobs)job.get(120,TimeUnit.SECONDS);
                    double elapsed=(System.nanoTime()-began)/1e9;
                    for(int i=0;i<requests;i++)raw.append(String.format(Locale.ROOT,"%s,%d,%d,%.6f%n",phase,round,i,latencies[i]/1e6));
                    Arrays.sort(latencies);
                    String row=String.format(Locale.ROOT,"%s,%d,%d,%d,%d,%.3f,%.6f,%.6f%n",phase,round,requests,concurrency,errors.get(),requests/elapsed,latencies[requests/2]/1e6,latencies[(int)Math.ceil(requests*.95)-1]/1e6);
                    summary.append(row);System.out.print(row);
                    if(errors.get()!=0) {Files.writeString(output.resolve(phase+"-summary.csv"),summary);Files.writeString(output.resolve(phase+"-raw.csv"),raw);throw new IllegalStateException("Correctness errors invalidate benchmark");}
                }
            }
            Files.writeString(output.resolve(phase+"-summary.csv"),summary);Files.writeString(output.resolve(phase+"-raw.csv"),raw);
            System.out.println("BENCHMARK PASSED: 10000 measured responses correct; latency samples and round summaries saved.");
        }
    }
    static void check(HttpResponse<String> response) {
        if(response.statusCode()!=200 || !response.body().contains("\"availableCount\":10") || !response.body().contains("\"id\":\"SLOT-991\""))
            throw new IllegalStateException("Unexpected availability result: "+response.statusCode());
    }
}
