package com.realestate.transaction.exception;

/** id에 해당하는 단지가 없을 때 던진다. */
public class BuildingNotFoundException extends RuntimeException {

    public BuildingNotFoundException(Long id) {
        super("단지를 찾을 수 없습니다. id=" + id);
    }
}
