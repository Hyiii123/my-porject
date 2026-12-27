package com.zhiwen.job;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import com.zhiwen.common.security.annotation.EnableCustomConfig;
import com.zhiwen.common.security.annotation.EnableRyFeignClients;

/**
 * 定时任务
 *
 * @author zhiwen
 */
@EnableCustomConfig
@EnableRyFeignClients
@SpringBootApplication
public class ZhiwenJobApplication
{
    public static void main(String[] args)
    {
        SpringApplication.run(com.zhiwen.job.ZhiwenJobApplication.class, args);
        System.out.println("(♥◠‿◠)ﾉﾞ  定时任务模块启动成功   ლ(´ڡ`ლ)ﾞ  \n" +
                " .-------.       ____     __        \n" +
                " |  _ _   \\      \\   \\   /  /    \n" +
                " | ( ' )  |       \\  _. /  '       \n" +
                " |(_ o _) /        _( )_ .'         \n" +
                " | (_,_).' __  ___(_ o _)'          \n" +
                " |  |\\ \\  |  ||   |(_,_)'         \n" +
                " |  | \\ `'   /|   `-'  /           \n" +
                " |  |  \\    /  \\      /           \n" +
                " ''-'   `'-'    `-..-'              ");
    }
}
