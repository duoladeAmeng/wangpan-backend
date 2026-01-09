package com.wangpan;

import com.wangpan.utils.HadoopTemplate;
import org.apache.commons.lang3.StringUtils;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import java.io.IOException;
import java.util.ArrayList;

@SpringBootTest(classes = WangPanApplicaton.class)
@RunWith(SpringRunner.class)
public class T2 {
    @Autowired
    private HadoopTemplate hadoopTemplate;

    @Test
    public void test() {
        String path="o4rnme9FB3/lYf7edaqUi";
        String[] pathArray = path.split("/");
        String orderBy = "field(file_id,\"" + StringUtils.join(pathArray, "\",\"") + "\")";
        System.out.println(orderBy);
    }


    @Test
    public void upload() throws IOException {
//        String srcFile="C:\\Users\\86156\\Pictures\\WeChat_20250101111656.mp4";
        String srcFile="D:\\CODEDIR\\java-workspace\\my-wangpan\\file\\202504\\2EF19Y6Ir2i";
        hadoopTemplate.uploadDirectory(srcFile,"/mydir/");
//        return "upload";
    }

}
