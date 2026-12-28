cmake_minimum_required(VERSION 3.22.1)
project(game)
add_library(game SHARED game.cpp)
target_link_options(game PRIVATE "-Wl,-z,max-page-size=16384")
