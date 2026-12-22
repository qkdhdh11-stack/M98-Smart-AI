package io.github.qkdhdh11stack.m98smartai;

import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/**
 * One remote transcription. Only a complete Korean clock/date/count question
 * may win early on the phone. No partials, translated text, or device commands.
 */
final class ShortRecognition {
    private static final ThreadPoolExecutor WORK = new ThreadPoolExecutor(
            0,3,15,TimeUnit.SECONDS,new SynchronousQueue<>(),r->{
                Thread thread=new Thread(r,"m98-short-question");
                thread.setDaemon(true);
                return thread;
            });
    static final long DELAY_MS=450;
    private ShortRecognition(){}

    // At most one speculative decode per button press. All input stays on the phone.
    // The result has no side effects until the final recording confirms the same end.
    static final class Preview {
        private final int untilMs;
        private final Future<String[]> task;
        private Preview(int length,Future<String[]> task){this.untilMs=length;this.task=task;}
        static boolean eligible(int frames,int quiet,boolean onset){
            return !onset && frames>=50 && frames<=250 && quiet>=360 && quiet<1200
                    && frames*20-quiet>500;
        }
        static Preview start(int frames,Callable<String[]> decoder){
            try{return new Preview(frames*20,WORK.submit(decoder));}
            catch(RejectedExecutionException busy){return null;}
        }
        boolean matches(int frames,int quiet,boolean onset){
            int length=frames*20;
            return !onset && length>=untilMs && length<=6000 && quiet>=0 &&
                    length-quiet<=untilMs-200;
        }
        void cancel(){task.cancel(true);}
        String[] result(){
            try{return task.get();}
            catch(InterruptedException e){Thread.currentThread().interrupt();return null;}
            catch(ExecutionException | CancellationException failed){return null;}
        }
        String[] ready(){return task.isDone()?result():null;}
    }
    static final class Result {
        final RearTurn online;
        final String[] detected;
        final boolean failure;
        Result(RearTurn online,String[] detected,boolean failure){
            this.online=online;this.detected=detected;this.failure=failure;
        }
        boolean quick(){
            return detected!=null && "ko".equals(detected[0])
                    && OfflineQuickAnswer.shortQuestion(detected[1]);
        }
    }

    private static Result network(Callable<RearTurn> call,BooleanSupplier current){
        if(!current.getAsBoolean())return new Result(null,null,false);
        try{return new Result(call.call(),null,false);}
        catch(Exception unavailable){return new Result(null,null,true);}
    }

    static Result run(Callable<RearTurn> cloud,Callable<String[]> device,
                      BooleanSupplier current,long delay)throws Exception {
        if(!current.getAsBoolean())return new Result(null,null,false);
        ExecutorCompletionService<Result> queue=new ExecutorCompletionService<>(WORK);
        Future<Result> remote;
        try{remote=queue.submit(()->network(cloud,current));}
        catch(RejectedExecutionException busy){return network(cloud,current);}
        Future<Result> phone=null;
        try{
            Future<Result> done=queue.poll(delay,TimeUnit.MILLISECONDS);
            if(done!=null)return done.get();
            if(current.getAsBoolean() && !remote.isDone()){
                try{
                    phone=queue.submit(()->{
                        if(!current.getAsBoolean() || remote.isDone())return null;
                        try{return new Result(null,device.call(),false);}
                        catch(Exception unavailable){return null;}
                    });
                }catch(RejectedExecutionException busy){ /* Use the original request. */ }
            }
            Result cached=null;
            while(current.getAsBoolean()){
                done=queue.poll(100,TimeUnit.MILLISECONDS);
                if(done==null)continue;
                Result answer=done.get();
                if(done==phone){
                    cached=answer;
                    if(answer!=null && answer.quick() && !remote.isDone())return answer;
                    continue;
                }
                if(answer.online!=null && !answer.online.source.isEmpty() &&
                        (answer.online.translated() || !OfflineQuickAnswer.timerRequest(WakePhrase.parse(answer.online.source).command)))
                    return answer;
                // Empty or failed cloud response: reuse the in-flight phone pass.
                if(phone!=null && cached==null){
                    while(current.getAsBoolean() && !phone.isDone())queue.poll(100,TimeUnit.MILLISECONDS);
                    if(phone.isDone())cached=phone.get();
                }
                return new Result(answer.online,cached==null?null:cached.detected,answer.failure);
            }
            return new Result(null,null,false);
        }finally{
            remote.cancel(true);
            if(phone!=null)phone.cancel(true);
        }
    }
}
