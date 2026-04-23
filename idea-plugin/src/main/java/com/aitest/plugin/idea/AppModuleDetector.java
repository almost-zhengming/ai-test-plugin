package com.aitest.plugin.idea;

import com.intellij.openapi.module.Module;
import com.intellij.openapi.module.ModuleUtilCore;
import com.intellij.openapi.project.Project;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiClass;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.search.searches.AnnotatedElementsSearch;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

final class AppModuleDetector {

    private static final Set<String> APPLICATION_ANNOTATIONS = new LinkedHashSet<String>(Arrays.asList(
        "org.springframework.boot.autoconfigure.SpringBootApplication",
        "org.springframework.boot.SpringBootConfiguration"
    ));

    private final Project project;
    private final JavaPsiFacade javaPsiFacade;
    private final GlobalSearchScope projectScope;

    AppModuleDetector(Project project) {
        this.project = project;
        this.javaPsiFacade = JavaPsiFacade.getInstance(project);
        this.projectScope = GlobalSearchScope.projectScope(project);
    }

    Set<String> detect() {
        if (project == null) {
            return Collections.emptySet();
        }
        LinkedHashSet<String> modules = new LinkedHashSet<String>();
        for (String annotationName : APPLICATION_ANNOTATIONS) {
            PsiClass annotationClass = javaPsiFacade.findClass(annotationName, GlobalSearchScope.allScope(project));
            if (annotationClass == null) {
                continue;
            }
            Collection<PsiClass> matches = AnnotatedElementsSearch.searchPsiClasses(annotationClass, projectScope).findAll();
            for (PsiClass psiClass : matches) {
                Module module = ModuleUtilCore.findModuleForPsiElement(psiClass);
                if (module != null && module.getName() != null && !module.getName().trim().isEmpty()) {
                    modules.add(module.getName().trim());
                }
            }
        }
        return modules;
    }
}
