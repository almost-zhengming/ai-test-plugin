package com.aitest.plugin.core.parser;

final class TopLevelMember {

    private final String declaration;
    private final boolean blockMember;

    TopLevelMember(String declaration, boolean blockMember) {
        this.declaration = declaration;
        this.blockMember = blockMember;
    }

    String getDeclaration() {
        return declaration;
    }

    boolean isBlockMember() {
        return blockMember;
    }
}
